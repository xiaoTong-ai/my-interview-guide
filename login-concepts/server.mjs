import http from 'node:http';
import { createReadStream } from 'node:fs';
import { fileURLToPath } from 'node:url';
const port = Number(process.env.PORT || 4176);
const allowed = new Set(['index.html', 'a.html', 'b.html', 'c.html', 'd.html', 'blue.css', 'styles.css', 'app.js', 'README.md']);
http.createServer((request, response) => {
  const pathname = new URL(request.url, 'http://localhost').pathname;
  const name = pathname === '/' ? 'index.html' : pathname.slice(1);
  if (!allowed.has(name)) { response.writeHead(404); response.end('Not found'); return; }
  const type = name.endsWith('.css') ? 'text/css' : name.endsWith('.js') ? 'text/javascript' : name.endsWith('.md') ? 'text/plain' : 'text/html';
  response.setHeader('Content-Type', type + '; charset=utf-8');
  response.setHeader('Cache-Control', 'no-store');
  const stream = createReadStream(fileURLToPath(new URL(name, import.meta.url)));
  stream.on('error', () => { if (!response.headersSent) response.writeHead(404); response.end('Not found'); });
  stream.pipe(response);
}).listen(port, '127.0.0.1', () => console.log('Login concepts: http://127.0.0.1:' + port));

