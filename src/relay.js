export function createRelay({ onMessage, onOpen }) {
  let ws = null, closed = false, delay = 500, timer = null;
  const connect = () => {
    ws = new WebSocket(`ws://${location.host}/relay`);
    ws.onopen = () => { delay = 500; onOpen?.(); };
    ws.onmessage = (e) => {
      let msg;
      try { msg = JSON.parse(e.data); } catch { return; }
      onMessage(msg);
    };
    ws.onclose = () => {
      if (closed) return;
      timer = setTimeout(connect, delay);
      delay = Math.min(delay * 2, 5000);
    };
  };
  connect();
  return {
    send(obj) { if (ws && ws.readyState === 1) ws.send(JSON.stringify(obj)); },
    close() { closed = true; clearTimeout(timer); ws.close(); },
  };
}
