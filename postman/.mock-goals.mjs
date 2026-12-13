import http from 'node:http';
const PORT = 18081;
const server = http.createServer((req, res) => {
  let body = '';
  req.on('data', (c) => (body += c));
  req.on('end', () => {
    res.writeHead(201, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({
      id: '11111111-1111-4111-8111-111111111111',
      name: 'QA накопительная цель',
      status: 'ACTIVE',
      targetAmount: 100000,
      savedAmount: 0,
      remainingAmount: 100000,
      progressPercent: 0,
    }));
  });
});
server.listen(PORT, '127.0.0.1', () => console.log('mock goals on', PORT));
