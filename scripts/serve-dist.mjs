// Preflight 生产模式静态服务器：托管 dist，并把 /api 反代到后端 8083。
// 用途：本地验收与演示；线上由 nginx 承担同样职责（见 README 部署一节）。
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
// dist 位于 frontend/dist；优先取环境变量，便于部署时覆盖
const DIST = process.env.PF_DIST || path.join(__dirname, '..', 'frontend', 'dist');
const PORT = Number(process.env.PF_WEB_PORT || 5174);
const API_TARGET = process.env.PF_API || 'http://127.0.0.1:8083';

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.jpg': 'image/jpeg',
  '.ico': 'image/x-icon',
  '.woff': 'font/woff',
  '.woff2': 'font/woff2',
  '.map': 'application/json; charset=utf-8',
};

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host}`);

  // ---- API 反向代理 ----
  if (url.pathname.startsWith('/api/')) {
    try {
      const target = new URL(url.pathname + url.search, API_TARGET);
      const headers = { ...req.headers };
      delete headers.host;
      delete headers.connection;

      const bodyChunks = [];
      for await (const chunk of req) bodyChunks.push(chunk);
      const body = bodyChunks.length ? Buffer.concat(bodyChunks) : undefined;

      const upstream = await fetch(target, {
        method: req.method,
        headers,
        body: ['GET', 'HEAD'].includes(req.method) ? undefined : body,
      });

      res.writeHead(upstream.status, {
        'Content-Type': upstream.headers.get('content-type') || 'application/json; charset=utf-8',
      });
      const buf = Buffer.from(await upstream.arrayBuffer());
      res.end(buf);
    } catch (e) {
      res.writeHead(502, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(JSON.stringify({ code: 502, message: '后端不可达: ' + e.message }));
    }
    return;
  }

  // ---- 静态文件 ----
  let rel = decodeURIComponent(url.pathname);
  if (rel === '/' || rel === '') rel = '/index.html';
  let filePath = path.join(DIST, rel);

  // 防路径穿越
  if (!filePath.startsWith(DIST)) {
    res.writeHead(403);
    res.end('Forbidden');
    return;
  }

  if (!fs.existsSync(filePath) || fs.statSync(filePath).isDirectory()) {
    // SPA 回退
    filePath = path.join(DIST, 'index.html');
  }

  try {
    const content = fs.readFileSync(filePath);
    const ext = path.extname(filePath).toLowerCase();
    res.writeHead(200, { 'Content-Type': MIME[ext] || 'application/octet-stream' });
    res.end(content);
  } catch {
    res.writeHead(404);
    res.end('Not Found');
  }
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`Preflight Web 已启动: http://127.0.0.1:${PORT}`);
  console.log(`静态目录: ${DIST}`);
  console.log(`API 代理: /api -> ${API_TARGET}`);
});
