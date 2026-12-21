// SPDX-License-Identifier: AGPL-3.0-only
// The build inserts the exact list of shell files and a content-based revision.
const cacheName = 'freeofy-' + REVISION
const urls = FILES.map(file => new URL(file, self.registration.scope).href)
self.addEventListener('install', event => event.waitUntil(
  caches.open(cacheName).then(cache => cache.addAll(urls.map(url => new Request(url, { cache: 'reload' }))))
))
self.addEventListener('activate', event => event.waitUntil((async () => {
  for (const key of await caches.keys()) {
    if (key.startsWith('freeofy-') && key !== cacheName) await caches.delete(key)
  }
  await self.clients.claim()
})()))
self.addEventListener('fetch', event => {
  const url = event.request.url === self.registration.scope ? urls[0] : event.request.url
  if (event.request.method === 'GET' && urls.includes(url)) {
    event.respondWith(caches.open(cacheName).then(cache => cache.match(url)).then(hit => hit || fetch(event.request)))
  }
})
