// Browser glue for the page itself (the Compose app is drawn on a canvas inside a shadow root).

// Compose draws on a canvas, so the browser never shows a hand over buttons. Its accessibility tree
// (hidden elements with roles, laid over the canvas) says where the clickable things are.
export function installHandCursor() {
    const clickable = new Set(['button', 'checkbox', 'switch', 'radio', 'menuitem', 'tab', 'link', 'option', 'slider']);
    let pending = false, x = 0, y = 0;
    const roleElements = (root, out) => {
        root.querySelectorAll('*').forEach((e) => {
            if (clickable.has(e.getAttribute('role'))) out.push(e);
            if (e.shadowRoot) roleElements(e.shadowRoot, out);
        });
        return out;
    };
    document.addEventListener('mousemove', (event) => {
        x = event.clientX;
        y = event.clientY;
        if (pending) return;
        pending = true;
        requestAnimationFrame(() => {
            pending = false;
            const host = document.querySelector('[tabindex]');
            if (!host) return;
            const over = roleElements(document, []).some((e) => {
                const r = e.getBoundingClientRect();
                return r.width > 0 && x >= r.left && x <= r.right && y >= r.top && y <= r.bottom;
            });
            host.style.cursor = over ? 'pointer' : '';
        });
    });
}

// Keeps the app's files for opening it offline (sw.js). Files loaded before the worker took over (first
// visit) are handed to it, so even the first visit opens offline later.
export function registerServiceWorker() {
    if (!('serviceWorker' in navigator)) return;
    navigator.serviceWorker.register('sw.js');
    navigator.serviceWorker.ready.then((registration) => setTimeout(() => {
        const urls = [location.href, ...performance.getEntriesByType('resource').map((e) => e.name)];
        registration.active?.postMessage({ type: 'cache', urls });
    }, 1000));
}

// Keyboard focus on the app, so Enter, Tab and Escape work without clicking first. False until the
// app's focusable element exists.
export function focusApp() {
    const e = document.querySelector('[tabindex]');
    if (!e) return false;
    e.focus();
    return true;
}

export function pageVisible() {
    return document.visibilityState === 'visible';
}
