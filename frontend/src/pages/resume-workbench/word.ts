// Minimal uncompressed OOXML archive for the standalone prototype.
export function downloadWord(draft: Record<string, string>) {
  const escape = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
  const paragraph = (text: string, title = false) => `<w:p><w:pPr><w:spacing w:after="120"/>${title ? '<w:keepNext/>' : ''}</w:pPr><w:r><w:rPr><w:rFonts w:ascii="Calibri" w:eastAsia="微软雅黑"/>${title ? '<w:b/><w:sz w:val="28"/>' : '<w:sz w:val="22"/>'}</w:rPr><w:t xml:space="preserve">${escape(text)}</w:t></w:r></w:p>`;
  const content = [[draft.name, draft.role, draft.contact], ['个人简介', draft.summary], ['专业技能', draft.skills], ['项目经历', draft.project, draft.period, draft.stack, draft.experience], ['教育经历', draft.education, draft.educationDate]].map(group => group.map((text, i) => text.split('\n').map(line => paragraph(line, i === 0)).join('')).join('')).join('');
  const files: Record<string, string> = {
    '[Content_Types].xml': '<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/></Types>',
    '_rels/.rels': '<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>',
    'word/document.xml': `<?xml version="1.0" encoding="UTF-8"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>${content}<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="850" w:right="850" w:bottom="850" w:left="850"/></w:sectPr></w:body></w:document>`,
  };
  const bytes: number[] = [], central: number[] = [];
  const u16 = (n: number) => [n & 255, (n >>> 8) & 255];
  const u32 = (n: number) => [...u16(n), ...u16(n >>> 16)];
  const encoder = new TextEncoder();
  for (const [path, text] of Object.entries(files)) {
    const name = Array.from(encoder.encode(path)), data = Array.from(encoder.encode(text));
    let crc = 0xffffffff;
    for (const b of data) { crc ^= b; for (let i = 0; i < 8; i++) crc = (crc >>> 1) ^ ((crc & 1) ? 0xedb88320 : 0); }
    crc = (crc ^ 0xffffffff) >>> 0;
    const offset = bytes.length;
    bytes.push(...u32(0x04034b50), ...u16(20), ...u16(0), ...u16(0), ...u16(0), ...u16(33), ...u32(crc), ...u32(data.length), ...u32(data.length), ...u16(name.length), ...u16(0), ...name, ...data);
    central.push(...u32(0x02014b50), ...u16(20), ...u16(20), ...u16(0), ...u16(0), ...u16(0), ...u16(33), ...u32(crc), ...u32(data.length), ...u32(data.length), ...u16(name.length), ...u16(0), ...u16(0), ...u16(0), ...u16(0), ...u32(0), ...u32(offset), ...name);
  }
  const offset = bytes.length;
  bytes.push(...central, ...u32(0x06054b50), ...u16(0), ...u16(0), ...u16(3), ...u16(3), ...u32(central.length), ...u32(offset), ...u16(0));
  const url = URL.createObjectURL(new Blob([new Uint8Array(bytes)], { type: 'application/vnd.openxmlformats-officedocument.wordprocessingml.document' }));
  const link = document.createElement('a'); link.href = url; link.download = `${draft.name || '简历'}-优化版.docx`; link.click(); setTimeout(() => URL.revokeObjectURL(url), 1000);
}

