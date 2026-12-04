// Upstream only needs a nonempty value to enable its composer. Real credentials
// stay in Android Keystore until a request to the official service is sent.
(() => {
  const marker = 'scriflow-managed';
  localStorage.setItem('chat-demo:api-key', marker);
  const fetchResource = window.fetch.bind(window);
  window.fetch = async (input, init) => {
    const url = new URL(input instanceof Request ? input.url : input, location.href);
    if (url.origin !== 'https://api.deepseek.com') return fetchResource(input, init);
    const headers = new Headers(init?.headers ?? (input instanceof Request ? input.headers : undefined));
    const key = await browser.runtime.sendNativeMessage('scriflowDeepSeek', 'credential');
    if (!key) throw new Error('Save a DeepSeek API key in Scriflow settings.');
    if (headers.get('x-api-key') === marker) headers.set('x-api-key', key);
    else if (headers.get('authorization') === 'Bearer ' + marker) headers.set('authorization', 'Bearer ' + key);
    else throw new Error('Open Scriflow settings to manage your DeepSeek key.');
    return fetchResource(input, { ...init, headers, redirect: 'error', credentials: 'omit' });
  };
})();

// Adapter for chat-demo v0.1.4's startRecording(onLimit) contract. Keep the
// spectrum and upstream WAV encoder while capturing at ASR's native sample rate.
window.scriflowRecord = async (onLimit, encodeWav) => {
  const audio = (action, id) => browser.runtime.sendNativeMessage('scriflowDeepSeek', {audio: action, id});
  const id = await audio('start');
  if (!id) throw new DOMException('Microphone unavailable', 'NotAllowedError');
  const chunks = [];
  let length = 0, active = true, context, analyser;
  const cancel = () => {
    if (!active) return;
    active = false;
    void audio('stop', id).catch(() => {});
    if (context) void context.close().catch(() => {});
  };
  try {
    context = new AudioContext();
    analyser = context.createAnalyser();
    analyser.fftSize = 512;
    const mute = context.createGain();
    mute.gain.value = 0;
    analyser.connect(mute).connect(context.destination);
    void context.resume().catch(() => {});
  } catch { /* Recording also works without spectrum playback. */ }
  const interrupted = () => {
    // The UI resets through its normal stop callback. Discard partial audio
    // when Android backgrounds the activity or the recorder fails.
    length = 0;
    chunks.length = 0;
    if (active) onLimit();
  };
  const collect = async () => {
    while (active) {
      const packet = await audio('read', id);
      if (!active) return;
      if (!packet) { interrupted(); return; }
      const bytes = Uint8Array.from(atob(packet), c => c.charCodeAt(0));
      const pcm = new DataView(bytes.buffer);
      const samples = Float32Array.from({length: bytes.length / 2}, (_, i) => pcm.getInt16(2*i, true) / 32768);
      chunks.push(samples);
      length += samples.length;
      if (analyser && context.state === 'running') {
        const buffer = context.createBuffer(1, samples.length, 16000);
        buffer.copyToChannel(samples, 0);
        const source = context.createBufferSource();
        source.buffer = buffer;
        source.connect(analyser);
        source.onended = () => source.disconnect();
        source.start();
      }
      if (length >= 16000 * 120) { onLimit(); return; }
    }
  };
  void collect().catch(interrupted);
  return {analyser, cancel, stop: async () => { cancel(); return length ? encodeWav(chunks, length) : null; }};
};
