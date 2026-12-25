// Item photos in the browser: from the camera (a full-screen view above the app, so it also works over
// a dialog) or from a file. Either way shrunk to a JPEG of at most MAX_SIDE px, handed over as base64.
const MAX_SIDE = 1024;

function toJpeg(source, width, height) {
    const scale = Math.min(1, MAX_SIDE / Math.max(width, height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(width * scale));
    canvas.height = Math.max(1, Math.round(height * scale));
    canvas.getContext('2d').drawImage(source, 0, 0, canvas.width, canvas.height);
    // The data URL is "data:image/jpeg;base64,<data>".
    return canvas.toDataURL('image/jpeg', 0.85).split(',')[1];
}

const message = (e) => String((e && e.message) || e);

export function pickPhoto(onPhoto, onError) {
    const input = document.createElement('input');
    input.type = 'file';
    input.accept = 'image/*';
    input.onchange = () => {
        const file = input.files && input.files[0];
        if (!file) return;
        // createImageBitmap turns the picture upright by its EXIF orientation.
        createImageBitmap(file)
            .then((bitmap) => onPhoto(toJpeg(bitmap, bitmap.width, bitmap.height)))
            .catch((e) => onError(message(e)));
    };
    input.click();
}

export function takePhoto(cancelLabel, shutterLabel, onPhoto, onError) {
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        onError('insecure'); // browsers only offer the camera on HTTPS (and localhost)
        return;
    }
    const overlay = document.createElement('div');
    overlay.style.cssText = 'position:fixed;inset:0;z-index:1000;background:#000;display:flex;flex-direction:column;';
    const video = document.createElement('video');
    video.setAttribute('playsinline', '');
    video.muted = true;
    video.style.cssText = 'flex:1;min-height:0;width:100%;object-fit:contain;';
    const bar = document.createElement('div');
    bar.style.cssText = 'display:flex;align-items:center;justify-content:space-around;padding:20px 16px calc(20px + env(safe-area-inset-bottom));';
    const cancel = document.createElement('button');
    cancel.textContent = cancelLabel;
    cancel.style.cssText = 'background:none;border:none;color:#fff;font:16px sans-serif;padding:12px;cursor:pointer;';
    const shutter = document.createElement('button');
    shutter.setAttribute('aria-label', shutterLabel);
    shutter.disabled = true;
    shutter.style.cssText = 'width:72px;height:72px;border-radius:50%;border:4px solid #fff;background:#fff8;cursor:pointer;';
    const spacer = document.createElement('div');
    spacer.style.width = cancel.style.width = '96px';
    bar.append(cancel, shutter, spacer);
    overlay.append(video, bar);
    document.body.appendChild(overlay);

    let stream = null;
    const close = () => {
        if (stream) stream.getTracks().forEach((t) => t.stop());
        overlay.remove();
        document.removeEventListener('keydown', onKey);
    };
    const onKey = (e) => { if (e.key === 'Escape') close(); };
    document.addEventListener('keydown', onKey);
    cancel.onclick = close;
    shutter.onclick = () => {
        const photo = toJpeg(video, video.videoWidth, video.videoHeight);
        close();
        onPhoto(photo);
    };
    navigator.mediaDevices
        .getUserMedia({ video: { facingMode: 'environment', width: { ideal: 1920 } }, audio: false })
        .then((s) => {
            stream = s;
            video.srcObject = s;
            return video.play();
        })
        .then(() => { shutter.disabled = false; shutter.focus(); })
        .catch((e) => { close(); onError(message(e)); });
}
