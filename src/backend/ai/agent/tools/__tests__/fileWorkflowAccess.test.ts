import type { RuntimeJsonValue } from '../../runtime';
import { createDataTools } from '../dataTools';
import { createFileRangeTools } from '../fileRangeTools';
import { createMediaTools } from '../mediaTools';
import { officeFiles } from '../officeFiles';
import { createPdfTools } from '../pdfTools';
import { createVersionTools } from '../versionTools';

jest.mock('../officeFiles', () => ({
  officeFiles: {
    resolveAvailable: jest.fn(),
    size: () => 100,
    localUri: () => 'file:///source',
    createFileEntry: jest.fn(),
    temporaryUri: () => 'file:///temporary',
    discard: jest.fn(),
  },
}));
jest.mock('@/backend/services/file/mediaOperations', () => ({
  canRenderMedia: true,
  canDecodeMedia: () => true,
  renderMedia: jest.fn(),
}));
jest.mock('@/backend/services/file/pdfOperations', () => ({ canProcessPdf: true }));

const id = '00000000-0000-7000-8000-000000000001';
const file = { file_entry_id: id };
const pair = { left: id, right: id };
const image = { file_entry_ids: [id], filename: 'photo.png', format: 'png' };
const access = { folderId: null, resolveRead: jest.fn(async () => id) };
const tools = [
  createFileRangeTools,
  createDataTools,
  createVersionTools,
  createPdfTools,
  createMediaTools,
].flatMap((factory) => factory(access));
function run(name: string, input: RuntimeJsonValue) {
  const tool = tools.find((item) => item.providerName === name)!;
  return tool.execute({
    input,
    signal: new AbortController().signal,
    toolCallId: name,
    turnId: 'turn',
  });
}

beforeEach(() => {
  jest.clearAllMocks();
});

test.each<[string, RuntimeJsonValue]>([
  ['read_archive', file],
  ['extract_archive', { ...file, path: 'info.txt' }],
  ['scan_text', file],
  ['query_data', { ...file, format: 'csv' }],
  ['diff_files', pair],
  ['compare_documents', pair],
  ['compare_workbooks', { ...pair, key: 'order' }],
  ['file_history', file],
  ['restore_version', { ...file, revision: 2, version_id: '00000000-0000-7000-8000-000000000002' }],
  ['read_pdf_page', { ...file, page: 1 }],
  ['process_pdf', { sources: [file], operation: 'compose', filename: 'out.pdf' }],
  ['process_image', image],
  ['process_media', { clips: [file], filename: 'audio.wav' }],
])(
  '%s checks a referenced ID before opening a file and never exposes a private path',
  async (name, input) => {
    access.resolveRead.mockRejectedValue(new Error('Outside workspace at file:///private'));
    const result = await run(name, input);
    expect(access.resolveRead).toHaveBeenCalledWith(file);
    expect(officeFiles.resolveAvailable).not.toHaveBeenCalled();
    expect(result).toMatchObject({ value: { status: 'error' }, artifacts: [] });
    expect(JSON.stringify(result)).not.toContain('file:///private');
  },
);

test('a source change during rendering discards the output before it is registered with the library', async () => {
  access.resolveRead.mockResolvedValue(id);
  for (const revision of [1, 2]) {
    jest.mocked(officeFiles.resolveAvailable).mockResolvedValueOnce(
      new Map([
        [
          id,
          {
            fileEntryId: id,
            name: 'source.jpg',
            mediaType: 'image/jpeg',
            size: 100,
            revision,
          },
        ],
      ]),
    );
  }
  await expect(run('process_image', image)).resolves.toMatchObject({
    value: { status: 'error', message: expect.stringContaining('changed') },
    artifacts: [],
  });
  expect(officeFiles.discard).toHaveBeenCalledWith('file:///temporary');
  expect(officeFiles.createFileEntry).not.toHaveBeenCalled();
});
