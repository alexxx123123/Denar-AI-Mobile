import { utils, write } from '@e965/xlsx';

import { readTable, tableQuery } from '../tableQuery';
import { workbookRows } from '../workbookRows';

const signal = new AbortController().signal;
function text(value: string) {
  const bytes = new TextEncoder().encode(value);
  return {
    size: bytes.length,
    read: (offset: number, length: number) => bytes.subarray(offset, offset + length),
  };
}

test('rates count the denominator before ranking and respect quoted multiline CSV', async () => {
  const query = tableQuery({
    aggregate: 'rate',
    column: 'refund',
    equals: 'yes',
    group_by: 'sku',
    order_by: 'value',
    descending: true,
    limit: 1,
  });
  await readTable(
    text('sku,refund\r\n"a,\n""b""",yes\r\nx,no\r\nx,yes\r\n'),
    'csv',
    signal,
    query.add,
  );
  expect(query.finish()).toMatchObject({
    scanned: 3,
    matched: 3,
    total: 2,
    rows: [{ group: 'a,\n"b"', count: 1, value: 1 }],
  });
});

test.each([
  ['json', '[{"id":1},{"id":2}]'],
  ['jsonl', '{"id":1}\n{"id":2}'],
  ['tsv', 'id\tname\n1\ta\n2\tb'],
] as const)('filters %s and sums numeric cells', async (format, value) => {
  const query = tableQuery({
    where: { column: 'id', op: 'gte', value: '2' },
    aggregate: 'sum',
    column: 'id',
  });
  await readTable(text(value), format, signal, query.add);
  expect(query.finish()).toMatchObject({ scanned: 2, matched: 1, rows: [{ value: 2 }] });
});

test.each(['a,a\n1,2', 'name\n"foo', 'x,y\n1', 'id\n"a"x', 'id\n23"x"'])(
  'rejects ambiguous CSV %s',
  async (value) => {
    await expect(readTable(text(value), 'csv', signal, tableQuery({}).add)).rejects.toThrow();
  },
);

test('reads the selected sheet and refuses invalid numeric values', () => {
  const book = utils.book_new();
  utils.book_append_sheet(
    book,
    utils.aoa_to_sheet([
      ['id', 'amount'],
      ['x', 10],
      ['y', 2],
    ]),
    'orders',
  );
  const bytes = write(book, { type: 'array', bookType: 'xlsx' });
  const query = tableQuery({ order_by: 'amount', limit: 1 });
  workbookRows(new Uint8Array(bytes), 'orders', query.add);
  expect(query.finish().rows).toEqual([{ id: 'y', amount: 2 }]);
  expect(() => tableQuery({ aggregate: 'sum', column: 'x' }).add({ x: 'N/A' })).toThrow('numeric');
});
