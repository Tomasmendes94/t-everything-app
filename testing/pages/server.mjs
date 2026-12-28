// The sites for scripts/autofill-test.sh, all from this PC: https on port 8443 and http on 8081. Which site it is comes from the address
// that the browser asks for. `node server.mjs <key.pem> <certificate.pem> <SHA-256 of the test app's certificate>`
import { readFileSync } from 'node:fs';
import { createServer as http } from 'node:http';
import { createServer as https } from 'node:https';

const [key, cert, app] = process.argv.slice(2);

const page = (title, body) => `<!doctype html><meta name="viewport" content="width=device-width"><title>${title}</title>
<style>body{font:18px sans-serif;margin:20px}input,button,iframe{display:block;font-size:18px;margin:14px 0;padding:10px;width:85%}</style><h2>${title}</h2>${body}`;
const form = (fields, to = '/in') => `<form action="${to}" method="post">${fields}<button>Go on</button></form>`;
const USER = '<input name="username" placeholder="Username" autocomplete="username">';
const PASSWORD = '<input type="password" name="password" placeholder="Password" autocomplete="current-password">';

const pages = {
  '/login': () => form(USER + PASSWORD),
  '/plain': () => form('<input name="f1" placeholder="Member"><input type="password" name="f2" placeholder="Secret">'),
  '/first': () => form(USER, '/second'),
  '/second': () => form(PASSWORD),
  '/signup': () => form('<input type="email" name="email" placeholder="E-mail"><input type="password" name="p1" placeholder="New password" autocomplete="new-password"><input type="password" name="p2" placeholder="And again" autocomplete="new-password">'),
  '/change': () => form(PASSWORD.replace('"Password"', '"Password now"') + '<input type="password" name="new" placeholder="New password" autocomplete="new-password">'),
  '/code': () => form('<input name="otp" placeholder="Code" autocomplete="one-time-code">'),
  // The username is here and the password in a frame of the other site, or the other way around.
  '/frame': (host) => `${USER}<iframe height="120" src="https://${host === 'harbour.example.com' ? 'harb0ur' : 'harbour'}.example.com:8443/inner"></iframe>`,
  '/inner': () => PASSWORD,
};

const answer = (request, response) => {
  const host = (request.headers.host ?? '').split(':')[0];
  const path = request.url.split('?')[0];
  let body = '';
  request.on('data', (part) => { body += part; });
  request.on('end', () => {
    const html = (title, text) => response.writeHead(200, { 'content-type': 'text/html; charset=utf-8' }).end(page(title, text));
    // Only harbour.example.com vouches for the app.
    if (path === '/.well-known/assetlinks.json' && host === 'harbour.example.com') {
      return response.writeHead(200, { 'content-type': 'application/json' }).end(JSON.stringify([{
        relation: ['delegate_permission/common.get_login_creds'],
        target: { namespace: 'android_app', package_name: 'com.example.quay', sha256_cert_fingerprints: [app.toUpperCase().match(/../g).join(':')] },
      }]));
    }
    if (path === '/in') return html(`In: ${[...new URLSearchParams(body).values()].join(' / ')}`, '');
    if (pages[path]) return html(host, pages[path](host));
    response.writeHead(404).end();
  });
};

https({ key: readFileSync(key), cert: readFileSync(cert) }, answer).listen(8443, '127.0.0.1');
http(answer).listen(8081, '127.0.0.1');
console.log('ready');
