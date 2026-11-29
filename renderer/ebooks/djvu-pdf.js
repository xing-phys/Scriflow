/** Write a fixed-page PDF with one JPEG per page. The caller streams each block to the tablet. */
export async function writeDjvuPdf(book, limit, emit, progress) {
  const count = book.sections.length;
  if (count < 1 || count > limit) throw Error('DjVu notebook import supports 1–' + limit + ' pages.');
  const text = new TextEncoder();
  const offsets = [0];
  let position = 0;
  async function write(value) {
    const bytes = typeof value === 'string' ? text.encode(value) : value;
    await emit(bytes);
    position += bytes.length;
  }
  async function object(id, value) {
    offsets[id] = position;
    await write(id + ' 0 obj\n' + value + '\nendobj\n');
  }
  async function stream(id, attributes, data) {
    offsets[id] = position;
    await write(id + ' 0 obj\n<< ' + attributes + ' /Length ' + data.length + ' >>\nstream\n');
    await write(data);
    await write('\nendstream\nendobj\n');
  }
  const canvas = document.createElement('canvas');
  try {
    await write('%PDF-1.4\n');
    await object(1, '<< /Type /Catalog /Pages 2 0 R >>');
    const pages = Array.from({ length: count }, (_, i) => (3 + i * 3) + ' 0 R').join(' ');
    await object(2, '<< /Type /Pages /Count ' + count + ' /Kids [' + pages + '] >>');
    for (let index = 0; index < count; index++) {
      const { bytes, width, height, pointWidth, pointHeight } = await book.rasterPage(index);
      if (!Number.isFinite(pointWidth) || !Number.isFinite(pointHeight) ||
          pointWidth < 1 || pointHeight < 1 || pointWidth > 14400 || pointHeight > 14400 ||
          width < 1 || height < 1 || width * height > 9 * 1024 * 1024)
        throw Error('This DjVu page has unsupported dimensions.');
      const w = pointWidth.toFixed(3), h = pointHeight.toFixed(3);
      canvas.width = width; canvas.height = height;
      const drawing = canvas.getContext('2d');
      drawing.putImageData(new ImageData(bytes, width, height), 0, 0);
      drawing.globalCompositeOperation = 'destination-over';
      drawing.fillStyle = '#fff'; drawing.fillRect(0, 0, width, height);
      const jpg = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', .92));
      if (!jpg) throw Error('Could not encode DjVu page ' + (index + 1) + '.');
      const id = 3 + 3 * index;
      await object(id, '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ' + w + ' ' + h + '] ' +
        '/Resources << /XObject << /PageImage ' + (id + 1) + ' 0 R >> >> /Contents ' + (id + 2) + ' 0 R >>');
      await stream(id + 1, '/Type /XObject /Subtype /Image /Width ' + width + ' /Height ' + height +
        ' /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode', new Uint8Array(await jpg.arrayBuffer()));
      await stream(id + 2, '', text.encode('q\n' + w + ' 0 0 ' + h + ' 0 0 cm\n/PageImage Do\nQ\n'));
      progress(index + 1, count);
    }
    const xref = position;
    let table = 'xref\n0 ' + offsets.length + '\n0000000000 65535 f \n';
    for (const offset of offsets.slice(1)) table += String(offset).padStart(10, '0') + ' 00000 n \n';
    await write(table + 'trailer\n<< /Size ' + offsets.length + ' /Root 1 0 R >>\nstartxref\n' + xref + '\n%%EOF\n');
  } finally { canvas.width = canvas.height = 1; }
}
