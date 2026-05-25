let currentJobId = null;
let eventSource = null;
let totalItems = 0;

// Check auth on load
window.addEventListener('DOMContentLoaded', () => {
  checkAuth();
  ['srcUrl', 'dstUrl'].forEach(id => {
    document.getElementById(id).addEventListener('input', updateStartBtn);
  });
});

async function checkAuth() {
  const res = await fetch('/auth/status');
  const data = await res.json();
  updateAuthUI(data.authenticated);
}

function updateAuthUI(isLoggedIn) {
  const status = document.getElementById('authStatus');
  const loginBtn = document.getElementById('loginBtn');
  const logoutBtn = document.getElementById('logoutBtn');
  const startBtn = document.getElementById('startBtn');

  if (isLoggedIn) {
    status.textContent = 'Đã đăng nhập';
    status.className = 'auth-status logged-in';
    loginBtn.style.display = 'none';
    logoutBtn.style.display = '';
    updateStartBtn();
  } else {
    status.textContent = 'Chưa đăng nhập';
    status.className = 'auth-status';
    loginBtn.style.display = '';
    logoutBtn.style.display = 'none';
    startBtn.disabled = true;
  }
}

function updateStartBtn() {
  const src = document.getElementById('srcUrl').value.trim();
  const dst = document.getElementById('dstUrl').value.trim();
  const startBtn = document.getElementById('startBtn');
  startBtn.disabled = !(src && dst);
}

async function login() {
  const res = await fetch('/auth');
  const data = await res.json();

  if (data.error) {
    document.getElementById('setupModal').style.display = 'flex';
    return;
  }

  const popup = window.open(data.auth_url, 'google_auth', 'width=500,height=600,scrollbars=yes');
  const timer = setInterval(() => {
    if (popup.closed) {
      clearInterval(timer);
      setTimeout(() => checkAuth(), 500);
    }
  }, 500);
}

async function logout() {
  await fetch('/auth/logout', { method: 'POST' });
  updateAuthUI(false);
}

function closeModal() {
  document.getElementById('setupModal').style.display = 'none';
}

async function pasteUrl(inputId) {
  try {
    const text = await navigator.clipboard.readText();
    document.getElementById(inputId).value = text;
    updateStartBtn();
  } catch {
    document.getElementById(inputId).focus();
  }
}

async function startTransfer() {
  const src = document.getElementById('srcUrl').value.trim();
  const dst = document.getElementById('dstUrl').value.trim();

  if (!src || !dst) return;

  const res = await fetch('/transfer/start', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ src, dst })
  });

  const data = await res.json();
  if (data.error) {
    showToast(data.error, 'error');
    return;
  }

  currentJobId = data.job_id;
  showProgressUI();
  listenProgress(data.job_id);
}

function showProgressUI() {
  document.getElementById('formCard').style.display = 'none';
  document.getElementById('progressCard').style.display = '';
  document.getElementById('resultActions').style.display = 'none';
  document.getElementById('cancelBtn').style.display = '';
  document.getElementById('progressTitle').textContent = 'Đang xử lý...';
  document.getElementById('progressFill').style.width = '0%';
  document.getElementById('progressFill').className = 'progress-fill';
  document.getElementById('progressPct').textContent = '0%';
  document.getElementById('countDisplay').textContent = '0 / 0 items';
  document.getElementById('logBox').innerHTML = '';
  totalItems = 0;
}

function listenProgress(jobId) {
  if (eventSource) eventSource.close();

  eventSource = new EventSource(`/transfer/stream/${jobId}`);
  eventSource.onmessage = (e) => {
    const msg = JSON.parse(e.data);
    handleMessage(msg);
  };
  eventSource.onerror = () => {
    appendLog('Mất kết nối đến server.', 'error');
    eventSource.close();
  };
}

function handleMessage(msg) {
  if (msg.type === 'ping') return;

  if (msg.total !== undefined && msg.total > 0) {
    totalItems = msg.total;
  }

  const current = msg.current || 0;
  const total = totalItems || msg.total || 1;
  const pct = msg.percent !== undefined ? msg.percent : Math.round((current / total) * 100);

  if (msg.type === 'progress' || msg.type === 'info') {
    if (msg.type === 'progress') {
      document.getElementById('progressFill').style.width = pct + '%';
      document.getElementById('progressPct').textContent = pct + '%';
      document.getElementById('countDisplay').textContent = `${current} / ${total} items`;
    }
    appendLog(msg.message, msg.type === 'info' ? 'info' : 'progress');
  }

  if (msg.type === 'error') {
    appendLog('⚠ ' + msg.message, 'error');
  }

  if (msg.type === 'done') {
    document.getElementById('progressFill').style.width = '100%';
    document.getElementById('progressFill').className = 'progress-fill success';
    document.getElementById('progressPct').textContent = '100%';
    document.getElementById('progressTitle').textContent = 'Hoàn thành!';
    appendLog('✓ ' + msg.message, 'done');
    finishUI();
    eventSource.close();
  }

  if (msg.type === 'fatal') {
    document.getElementById('progressFill').className = 'progress-fill error';
    document.getElementById('progressTitle').textContent = 'Có lỗi xảy ra';
    appendLog('✗ ' + msg.message, 'fatal');
    finishUI();
    eventSource.close();
  }

  if (msg.type === 'cancelled') {
    document.getElementById('progressTitle').textContent = 'Đã huỷ';
    appendLog('— ' + msg.message, 'cancelled');
    finishUI();
    eventSource.close();
  }
}

function appendLog(text, type) {
  const box = document.getElementById('logBox');
  const line = document.createElement('div');
  line.className = `log-line log-${type}`;
  line.textContent = `[${timeNow()}] ${text}`;
  box.appendChild(line);
  box.scrollTop = box.scrollHeight;
}

function timeNow() {
  return new Date().toLocaleTimeString('vi-VN', { hour12: false });
}

function finishUI() {
  document.getElementById('cancelBtn').style.display = 'none';
  document.getElementById('resultActions').style.display = 'flex';
  currentJobId = null;
}

async function cancelTransfer() {
  if (!currentJobId) return;
  await fetch(`/transfer/cancel/${currentJobId}`, { method: 'POST' });
  appendLog('Đang huỷ...', 'info');
}

function resetForm() {
  if (eventSource) { eventSource.close(); eventSource = null; }
  document.getElementById('progressCard').style.display = 'none';
  document.getElementById('formCard').style.display = '';
  document.getElementById('srcUrl').value = '';
  document.getElementById('dstUrl').value = '';
  updateStartBtn();
}

function showToast(msg, type) {
  const t = document.createElement('div');
  t.textContent = msg;
  Object.assign(t.style, {
    position: 'fixed', bottom: '24px', left: '50%', transform: 'translateX(-50%)',
    background: type === 'error' ? '#d93025' : '#0f9d58',
    color: 'white', padding: '12px 22px', borderRadius: '8px',
    fontSize: '14px', boxShadow: '0 4px 16px rgba(0,0,0,.2)', zIndex: 200,
    maxWidth: '90vw', textAlign: 'center'
  });
  document.body.appendChild(t);
  setTimeout(() => t.remove(), 4000);
}
