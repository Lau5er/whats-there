// Keeps the app's own files so the web app also opens without a connection. Network first, so a new
// server version is used as soon as it is reachable; the API is never cached (the app keeps its data
// in its own database and syncs when online).
const CACHE = 'whatsthere-app';

self.addEventListener('install', () => self.skipWaiting());
self.addEventListener('activate', (event) => event.waitUntil(self.clients.claim()));

// The page lists the files it loaded before this worker took over (first visit), so even the first
// visit can be opened offline later. Each file on its own: one missing file must not stop the rest.
self.addEventListener('message', (event) => {
    if (event.data?.type !== 'cache' || !Array.isArray(event.data.urls)) return;
    const urls = event.data.urls.filter((u) => {
        const url = new URL(u, self.location.href);
        return url.origin === self.location.origin && !url.pathname.startsWith('/api/');
    });
    event.waitUntil(caches.open(CACHE).then((cache) => Promise.all(urls.map((u) => cache.add(u).catch(() => {})))));
});

self.addEventListener('fetch', (event) => {
    const url = new URL(event.request.url);
    if (event.request.method !== 'GET' || url.origin !== self.location.origin || url.pathname.startsWith('/api/')) return;
    event.respondWith(
        fetch(event.request)
            .then((response) => {
                if (response.ok) {
                    const copy = response.clone();
                    caches.open(CACHE).then((cache) => cache.put(event.request, copy));
                }
                return response;
            })
            .catch(() => caches.match(event.request).then((cached) => cached || Response.error()))
    );
});
