/** 原样打包工作台导出文件与浏览器扩展，不依赖服务端压缩服务。 */
export type ZipFileEntry = {
  path: string;
  data: Blob | ArrayBuffer | ArrayBufferView | string;
  lastModified?: Date | undefined;
};

type PreparedZipFileEntry = {
  path: string;
  nameBytes: Uint8Array;
  data: Uint8Array;
  crc: number;
  date: Date;
};

const encoder = new TextEncoder();
let crcTable: Uint32Array | null = null;

function normalizeZipPath(path: unknown): string {
  const cleaned = String(path || "")
    .replace(/\\/g, "/")
    .replace(/^\/+/, "")
    .trim();
  const parts = cleaned.split("/").filter((part) => part && part !== "." && part !== "..");
  return parts.join("/") || "file";
}

function crc32Table(): Uint32Array {
  if (crcTable) return crcTable;
  const table = new Uint32Array(256);
  for (let index = 0; index < 256; index += 1) {
    let value = index;
    for (let bit = 0; bit < 8; bit += 1) {
      value = value & 1 ? 0xedb88320 ^ (value >>> 1) : value >>> 1;
    }
    table[index] = value >>> 0;
  }
  crcTable = table;
  return table;
}

function crc32(bytes: Uint8Array): number {
  const table = crc32Table();
  let crc = 0xffffffff;
  for (let index = 0; index < bytes.length; index += 1) {
    crc = (table[(crc ^ (bytes[index] || 0)) & 0xff] || 0) ^ (crc >>> 8);
  }
  return (crc ^ 0xffffffff) >>> 0;
}

async function toUint8Array(data: ZipFileEntry["data"]): Promise<Uint8Array> {
  if (typeof data === "string") return encoder.encode(data);
  if (data instanceof Blob) return new Uint8Array(await data.arrayBuffer());
  if (data instanceof ArrayBuffer) return new Uint8Array(data);
  if (ArrayBuffer.isView(data)) {
    return new Uint8Array(data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength));
  }
  return new Uint8Array();
}

function dosDateTime(date: Date): { date: number; time: number } {
  const year = Math.max(1980, date.getFullYear());
  return {
    date: ((year - 1980) << 9) | ((date.getMonth() + 1) << 5) | date.getDate(),
    time: (date.getHours() << 11) | (date.getMinutes() << 5) | Math.floor(date.getSeconds() / 2),
  };
}

function writeUint16(view: DataView, offset: number, value: number): void {
  view.setUint16(offset, value & 0xffff, true);
}

function writeUint32(view: DataView, offset: number, value: number): void {
  view.setUint32(offset, value >>> 0, true);
}

function localFileHeader(entry: PreparedZipFileEntry): Uint8Array {
  const { date, time } = dosDateTime(entry.date);
  const header = new Uint8Array(30);
  const view = new DataView(header.buffer);
  writeUint32(view, 0, 0x04034b50);
  writeUint16(view, 4, 20);
  writeUint16(view, 6, 0x0800);
  writeUint16(view, 8, 0);
  writeUint16(view, 10, time);
  writeUint16(view, 12, date);
  writeUint32(view, 14, entry.crc);
  writeUint32(view, 18, entry.data.length);
  writeUint32(view, 22, entry.data.length);
  writeUint16(view, 26, entry.nameBytes.length);
  writeUint16(view, 28, 0);
  return header;
}

function centralDirectoryHeader(entry: PreparedZipFileEntry, localHeaderOffset: number): Uint8Array {
  const { date, time } = dosDateTime(entry.date);
  const header = new Uint8Array(46);
  const view = new DataView(header.buffer);
  writeUint32(view, 0, 0x02014b50);
  writeUint16(view, 4, 20);
  writeUint16(view, 6, 20);
  writeUint16(view, 8, 0x0800);
  writeUint16(view, 10, 0);
  writeUint16(view, 12, time);
  writeUint16(view, 14, date);
  writeUint32(view, 16, entry.crc);
  writeUint32(view, 20, entry.data.length);
  writeUint32(view, 24, entry.data.length);
  writeUint16(view, 28, entry.nameBytes.length);
  writeUint16(view, 30, 0);
  writeUint16(view, 32, 0);
  writeUint16(view, 34, 0);
  writeUint16(view, 36, 0);
  writeUint32(view, 38, 0);
  writeUint32(view, 42, localHeaderOffset);
  return header;
}

function endOfCentralDirectory(
  entryCount: number,
  centralDirectorySize: number,
  centralDirectoryOffset: number
): Uint8Array {
  const header = new Uint8Array(22);
  const view = new DataView(header.buffer);
  writeUint32(view, 0, 0x06054b50);
  writeUint16(view, 4, 0);
  writeUint16(view, 6, 0);
  writeUint16(view, 8, entryCount);
  writeUint16(view, 10, entryCount);
  writeUint32(view, 12, centralDirectorySize);
  writeUint32(view, 16, centralDirectoryOffset);
  writeUint16(view, 20, 0);
  return header;
}

function bytesToBlobPart(bytes: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(bytes.length);
  copy.set(bytes);
  return copy.buffer;
}

export async function createZipBlob(files: ZipFileEntry[]): Promise<Blob> {
  const preparedFiles: PreparedZipFileEntry[] = [];
  for (const file of files) {
    const data = await toUint8Array(file.data);
    const path = normalizeZipPath(file.path);
    preparedFiles.push({
      path,
      nameBytes: encoder.encode(path),
      data,
      crc: crc32(data),
      date: file.lastModified || new Date(),
    });
  }

  const parts: Uint8Array[] = [];
  const centralDirectoryParts: Uint8Array[] = [];
  let offset = 0;
  for (const file of preparedFiles) {
    const localHeader = localFileHeader(file);
    parts.push(localHeader, file.nameBytes, file.data);
    centralDirectoryParts.push(centralDirectoryHeader(file, offset), file.nameBytes);
    offset += localHeader.length + file.nameBytes.length + file.data.length;
  }

  const centralDirectoryOffset = offset;
  const centralDirectorySize = centralDirectoryParts.reduce((total, part) => total + part.length, 0);
  parts.push(
    ...centralDirectoryParts,
    endOfCentralDirectory(preparedFiles.length, centralDirectorySize, centralDirectoryOffset)
  );

  return new Blob(parts.map(bytesToBlobPart), { type: "application/zip" });
}
