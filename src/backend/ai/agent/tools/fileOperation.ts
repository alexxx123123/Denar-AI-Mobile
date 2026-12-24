import { File, FileMode } from 'expo-file-system';
import type * as z from 'zod';

import { FileOperationError, type TextSource } from '@/backend/services/file/fileRanges';
import { describeManagedTextFailure, ManagedTextError } from '@/backend/services/file/utf8Text';
import { createConcurrencySlots } from '@/backend/utils/concurrencySlots';
import {
  BUILT_IN_TOOL_CATALOG,
  type BuiltInToolCapabilityId,
} from '@/shared/data/types/builtInTool';
import { type FileEntry, filenameExtension, SafeNameSchema } from '@/shared/data/types/file';

import type { ManagedFileFact } from '../resources/managedFileResolver';
import type { RuntimeTool, RuntimeToolResult } from '../runtime';
import { officeFiles } from './officeFiles';
import { toRuntimeInputSchema, toolValidationError } from './runtimeToolSchema';
import type { WorkspaceFileAccess } from './workspaceFileAccess';

export type FileAccess = Pick<WorkspaceFileAccess, 'resolveRead' | 'folderId'>;
export type LocalSource = ManagedFileFact & { uri: string };

// Serialize heavy processing across concurrent calls, including calls from scripts.
const jobs = createConcurrencySlots(1);

export function fileOperation<T>(
  id: BuiltInToolCapabilityId,
  displayName: string,
  description: string,
  schema: z.ZodType<T>,
  run: (input: T, signal: AbortSignal) => Promise<RuntimeToolResult>,
): RuntimeTool {
  const spec = BUILT_IN_TOOL_CATALOG[id];
  return {
    ref: { source: 'builtin', capabilityId: id },
    providerName: id,
    displayName,
    description,
    deferred: true,
    approval: spec.defaultApproval,
    effect: spec.effect,
    inputSchema: toRuntimeInputSchema(schema, 'input'),
    async execute({ input, signal }) {
      const parsed = schema.safeParse(input);
      if (!parsed.success)
        return {
          value: { status: 'error', message: toolValidationError(parsed.error) },
          artifacts: [],
        };
      const release = await jobs.acquire(signal);
      try {
        signal.throwIfAborted();
        return await run(parsed.data, signal);
      } catch (error) {
        signal.throwIfAborted();
        const message =
          error instanceof FileOperationError
            ? error.message
            : error instanceof ManagedTextError
              ? describeManagedTextFailure(error.failure, 1024 * 1024)
              : 'Operation failed. Check file access, format and available storage.';
        return { value: { status: 'error', message }, artifacts: [] };
      } finally {
        release();
      }
    },
  };
}

export async function localSource(access: FileAccess, fileEntryId: string): Promise<LocalSource> {
  const id = await access.resolveRead({ file_entry_id: fileEntryId });
  const file = (await officeFiles.resolveAvailable([id])).get(id);
  const uri = file && officeFiles.localUri(file);
  if (!file || !uri || officeFiles.size(uri) !== file.size)
    throw new FileOperationError('File unavailable or changed.');
  return { ...file, uri };
}

export async function checkSource(access: FileAccess, source: LocalSource) {
  const current = await localSource(access, source.fileEntryId);
  if (
    source.revision !== current.revision ||
    source.size !== current.size ||
    source.uri !== current.uri
  )
    throw new FileOperationError('File changed during processing. Retry with the current version.');
}

export async function withBytes<T>(
  access: FileAccess,
  id: string,
  run: (source: TextSource, file: LocalSource) => Promise<T>,
) {
  const file = await localSource(access, id);
  const handle = new File(file.uri).open(FileMode.ReadOnly);
  try {
    const result = await run(
      {
        size: file.size,
        readAsync(offset, length) {
          handle.offset = offset;
          return handle.readBytes(Math.min(length, file.size - offset));
        },
        read(offset, length) {
          handle.offset = offset;
          return handle.readBytesSync(Math.min(length, file.size - offset));
        },
      },
      file,
    );
    await checkSource(access, file);
    return result;
  } finally {
    handle.close();
  }
}

/** Only a verified, closed output is published. Partial files never become tool artifacts. */
export async function publishFile(
  access: FileAccess,
  name: string,
  mediaType: string,
  signal: AbortSignal,
  write: (uri: string) => Promise<void>,
  provenance: 'imported' | 'generated' = 'generated',
): Promise<RuntimeToolResult> {
  if (!SafeNameSchema.safeParse(name).success) throw new FileOperationError('Invalid output name.');
  const uri = officeFiles.temporaryUri('tmp');
  try {
    await write(uri);
    signal.throwIfAborted();
    const entry = await officeFiles.createFileEntry(
      {
        uri,
        name,
        mediaType,
        provenance,
        folderId: access.folderId,
        workspaceFolderId: access.folderId,
      },
      signal,
    );
    return createdFile(entry);
  } finally {
    officeFiles.discard(uri);
  }
}

export function createdFile(entry: FileEntry): RuntimeToolResult {
  return {
    value: {
      status: 'created',
      fileEntryId: entry.id,
      filename: entry.filename,
      size: entry.size,
    },
    artifacts: [
      {
        ref: { kind: 'managed-file', fileEntryId: entry.id },
        name: entry.filename,
        mediaType: entry.mediaType,
        kind: 'created',
      },
    ],
  };
}

/** The model's filename with the format's extension, or null when it names another format. */
export function normalizeOutputFilename(name: string, format: string): string | null {
  const extension = filenameExtension(name);
  const filename = extension ? name : `${name}.${format}`;
  return (extension && extension !== format) || !SafeNameSchema.safeParse(filename).success
    ? null
    : filename;
}
