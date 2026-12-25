// Barcode detection for the scanner: the browser's own BarcodeDetector where it reads EAN/UPC
// (Chrome on Android, macOS), otherwise the zxing-wasm one, served from our own origin.
import { BarcodeDetector as Ponyfill, prepareZXingModule } from 'barcode-detector/ponyfill';

const wasmUrl = new URL('zxing-wasm/reader/zxing_reader.wasm', import.meta.url).href;
prepareZXingModule({
    overrides: {
        locateFile: (path, prefix) => (path.endsWith('.wasm') ? wasmUrl : prefix + path),
    },
});

const formats = ['ean_13', 'ean_8', 'upc_a', 'upc_e'];

async function createDetector() {
    const Native = globalThis.BarcodeDetector;
    if (Native) {
        try {
            const supported = await Native.getSupportedFormats();
            if (formats.every((f) => supported.includes(f))) return new Native({ formats });
        } catch (e) {
            // fall through to the ponyfill
        }
    }
    return new Ponyfill({ formats });
}

// Looks at the video a few times a second and calls onCode with each code it sees. Returns a stop function.
export function scanVideo(video, onCode, onError) {
    let stopped = false;
    let busy = false;
    const detectorPromise = createDetector();
    const timer = setInterval(async () => {
        if (stopped || busy || video.readyState < 2) return;
        busy = true;
        try {
            const detector = await detectorPromise;
            const codes = await detector.detect(video);
            const code = codes.find((c) => c.rawValue);
            if (code && !stopped) onCode(code.rawValue);
        } catch (e) {
            onError(String((e && e.message) || e));
        } finally {
            busy = false;
        }
    }, 250);
    return () => {
        stopped = true;
        clearInterval(timer);
    };
}

// Starts the back camera on the given video element. Returns a stop function.
export function startCamera(video, onError) {
    let stream = null;
    let stopped = false;
    // Browsers only offer the camera on HTTPS (and localhost).
    if (!navigator.mediaDevices || !navigator.mediaDevices.getUserMedia) {
        onError('insecure');
        return () => {};
    }
    navigator.mediaDevices
        .getUserMedia({ video: { facingMode: 'environment' }, audio: false })
        .then((s) => {
            if (stopped) {
                s.getTracks().forEach((t) => t.stop());
                return;
            }
            stream = s;
            video.srcObject = s;
            return video.play();
        })
        .catch((e) => onError(String((e && e.message) || e)));
    return () => {
        stopped = true;
        if (stream) stream.getTracks().forEach((t) => t.stop());
        video.srcObject = null;
    };
}
