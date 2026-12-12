import http from 'node:http';
import { createReadStream } from 'node:fs';
import { fileURLToPath } from 'node:url';
const port = Number(process.env.PORT || 4175);
const files = new Map([['/', ['index.html', 'text/html; charset=utf-8']], ['/index.html', ['index.html', 'text/html; charset=utf-8']], ['/app.js', ['app.js', 'text/javascript; charset=utf-8']], ['/styles.css', ['styles.css', 'text/css; charset=utf-8']], ['/design.md', ['../design.md', 'text/plain; charset=utf-8']]]);
http.createServer((req, res) => {
  const entry = files.get(new URL(req.url, 'http://localhost').pathname);
  if (!entry) { res.writeHead(404); res.end('Not found'); return; }
  res.setHeader('Content-Type', entry[1]);
  res.setHeader('Cache-Control', 'no-store');
  const stream = createReadStream(fileURLToPath(new URL(entry[0], import.meta.url)));
  stream.on('error', () => { if (!res.headersSent) res.writeHead(404); res.end('Not found'); });
  stream.pipe(res);
}).listen(port, '127.0.0.1', () => console.log('Prototype: http://127.0.0.1:' + port));
