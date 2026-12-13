export function renderAdminDashboardHtml() {
  return `<!DOCTYPE html>
<html lang="ar" dir="rtl">
<head>
  <meta charset="UTF-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
  <title>Globe IPTV — Admin Subscriptions Dashboard</title>
  <style>
    :root {
      --bg: #07090f;
      --surface: #111622;
      --surface2: #182032;
      --border: #253048;
      --cyan: #00e5ff;
      --green: #00e676;
      --amber: #ffab40;
      --purple: #b388ff;
      --red: #ff5252;
      --text: #f3f6fc;
      --muted: #93a1bc;
    }
    * { box-sizing: border-box; }
    body {
      margin: 0;
      font-family: "Segoe UI", Tahoma, Arial, sans-serif;
      background: radial-gradient(circle at top right, #0e1e2e 0%, var(--bg) 52%);
      color: var(--text);
      min-height: 100vh;
    }
    .wrap { max-width: 1180px; margin: 0 auto; padding: 24px 18px 60px; }
    .topbar {
      display: flex; justify-content: space-between; align-items: center; flex-wrap: wrap;
      gap: 12px; margin-bottom: 24px; padding-bottom: 16px; border-bottom: 1px solid var(--border);
    }
    .brand { display: flex; align-items: center; gap: 12px; }
    .logo {
      width: 42px; height: 42px; border-radius: 12px;
      background: linear-gradient(135deg, var(--cyan), #0077ff);
      display: flex; align-items: center; justify-content: center;
      font-weight: 900; color: #04121b; font-size: 20px;
    }
    h1 { margin: 0; font-size: 22px; }
    .sub { color: var(--muted); font-size: 13px; margin-top: 2px; }
    .card {
      background: var(--surface); border: 1px solid var(--border);
      border-radius: 16px; padding: 20px;
    }
    .login-box { max-width: 420px; margin: 60px auto; }
    label { display: block; font-size: 13px; color: var(--muted); margin-bottom: 6px; }
    input, select {
      width: 100%; padding: 12px 14px; border-radius: 10px;
      border: 1px solid var(--border); background: #0a0e18; color: var(--text);
      font-size: 15px; outline: none; margin-bottom: 14px;
    }
    input:focus { border-color: var(--cyan); }
    button {
      border: 1px solid var(--border); background: var(--surface2); color: var(--text);
      border-radius: 10px; padding: 9px 14px; font-size: 13px; font-weight: 700;
      cursor: pointer; transition: .15s;
    }
    button:hover { border-color: var(--cyan); }
    button.primary { background: var(--cyan); color: #04131c; border-color: var(--cyan); }
    button.danger { background: rgba(255,82,82,.14); color: var(--red); border-color: rgba(255,82,82,.4); }
    button.active-chip { background: rgba(0,229,255,.16); color: var(--cyan); border-color: var(--cyan); }
    .stats {
      display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
      gap: 12px; margin-bottom: 20px;
    }
    .stat { background: var(--surface); border: 1px solid var(--border); border-radius: 14px; padding: 16px; }
    .stat .k { font-size: 12px; color: var(--muted); }
    .stat .v { font-size: 28px; font-weight: 900; margin-top: 6px; }
    .toolbar {
      display: flex; flex-wrap: wrap; gap: 10px; align-items: center;
      margin-bottom: 16px;
    }
    .toolbar input { flex: 1; min-width: 220px; margin: 0; }
    .chips { display: flex; flex-wrap: wrap; gap: 8px; }
    .user-list { display: flex; flex-direction: column; gap: 12px; }
    .user-card {
      background: var(--surface); border: 1px solid var(--border); border-radius: 14px;
      padding: 16px; display: flex; flex-direction: column; gap: 12px;
    }
    .user-head {
      display: flex; justify-content: space-between; align-items: flex-start;
      flex-wrap: wrap; gap: 10px;
    }
    .uname { font-size: 17px; font-weight: 800; }
    .meta { font-size: 12px; color: var(--muted); margin-top: 3px; }
    .badges { display: flex; flex-wrap: wrap; gap: 6px; align-items: center; }
    .badge {
      padding: 4px 10px; border-radius: 999px; font-size: 11px; font-weight: 800;
      letter-spacing: .3px;
    }
    .b-free { background: rgba(147,161,188,.18); color: #cfd8ea; }
    .b-pro { background: rgba(0,229,255,.18); color: var(--cyan); }
    .b-ultra { background: rgba(179,136,255,.22); color: var(--purple); }
    .b-admin { background: rgba(255,171,64,.2); color: var(--amber); }
    .b-off { background: rgba(255,82,82,.2); color: var(--red); }
    .controls {
      display: flex; flex-wrap: wrap; gap: 8px; align-items: center;
      padding-top: 10px; border-top: 1px solid rgba(255,255,255,.06);
    }
    .controls select { width: auto; margin: 0; padding: 8px 10px; font-size: 13px; }
    .toast {
      position: fixed; bottom: 20px; left: 50%; transform: translateX(-50%);
      background: #102636; border: 1px solid var(--cyan); color: var(--text);
      padding: 12px 20px; border-radius: 12px; font-size: 14px; font-weight: 700;
      display: none; z-index: 99;
    }
    .err { color: var(--red); font-size: 13px; margin-bottom: 10px; }
    .hidden { display: none !important; }
  </style>
</head>
<body>
  <div class="wrap">
    <div class="topbar">
      <div class="brand">
        <div class="logo">G</div>
        <div>
          <h1>Globe IPTV — لوحة إدارة الاشتراكات</h1>
          <div class="sub">Free (2 Providers) • Pro (15 Providers + Cast) • Ultra (All Providers + Live TV + Cast + Downloads)</div>
        </div>
      </div>
      <div id="admin-actions" class="hidden" style="display:flex;gap:8px;align-items:center;">
        <span id="admin-name" class="badge b-admin"></span>
        <button id="btn-refresh" type="button">تحديث</button>
        <button id="btn-logout" type="button" class="danger">تسجيل خروج</button>
      </div>
    </div>

    <div id="login-view" class="card login-box">
      <h2 style="margin:0 0 14px;">تسجيل دخول الأدمن</h2>
      <div id="login-err" class="err hidden"></div>
      <form id="login-form">
        <label>اسم المستخدم (Admin)</label>
        <input id="l-user" autocomplete="username" placeholder="navarisun" required />
        <label>كلمة المرور</label>
        <input id="l-pass" type="password" autocomplete="current-password" placeholder="••••••••" required />
        <button type="submit" class="primary" style="width:100%;padding:12px;">دخول للداشبورد</button>
      </form>
    </div>

    <div id="dash-view" class="hidden">
      <div class="stats">
        <div class="stat"><div class="k">إجمالي المستخدمين</div><div class="v" id="s-total">0</div></div>
        <div class="stat"><div class="k">الحسابات النشطة</div><div class="v" style="color:var(--green)" id="s-active">0</div></div>
        <div class="stat"><div class="k">Free (2 بروفايدرز)</div><div class="v" id="s-free">0</div></div>
        <div class="stat"><div class="k">Pro (15 بروفايدر)</div><div class="v" style="color:var(--cyan)" id="s-pro">0</div></div>
        <div class="stat"><div class="k">Ultra (كل الصلاحيات + Live TV)</div><div class="v" style="color:var(--purple)" id="s-ultra">0</div></div>
      </div>

      <div class="toolbar">
        <input id="search-q" placeholder="ابحث باسم المستخدم أو الاسم..." />
        <div class="chips" id="filter-chips">
          <button type="button" class="active-chip" data-filter="all">الكل</button>
          <button type="button" data-filter="free">Free</button>
          <button type="button" data-filter="pro">Pro</button>
          <button type="button" data-filter="ultra">Ultra</button>
          <button type="button" data-filter="suspended">موقوف</button>
        </div>
      </div>

      <div id="user-list" class="user-list"></div>
    </div>
  </div>
  <div id="toast" class="toast"></div>

  <script>
    let token = sessionStorage.getItem('globe_admin_token') || '';
    let allUsers = [];
    let currentFilter = 'all';
    let searchTimer = null;

    function toast(msg) {
      const el = document.getElementById('toast');
      el.textContent = msg;
      el.style.display = 'block';
      clearTimeout(window._tt);
      window._tt = setTimeout(() => { el.style.display = 'none'; }, 3000);
    }

    function fmtDate(ms) {
      if (!ms || ms <= 0) return '—';
      try { return new Date(ms).toLocaleDateString('ar-EG', { year:'numeric', month:'short', day:'numeric' }); }
      catch { return new Date(ms).toISOString().slice(0,10); }
    }

    function fmtExpiry(u) {
      if (u.role === 'admin') return 'Admin (مدى الحياة)';
      if (u.plan === 'free') return 'باقة مجانية (2 بروفايدرز)';
      if (!u.planExpiresAt || u.planExpiresAt <= 0) return 'مدى الحياة (Lifetime)';
      const days = Math.ceil((u.planExpiresAt - Date.now()) / 86400000);
      if (days <= 0) return 'منتهية';
      return 'متبقي ' + days + ' يوم (' + fmtDate(u.planExpiresAt) + ')';
    }

    async function api(path, method = 'GET', body = null) {
      const opts = { method, headers: { 'Content-Type': 'application/json' } };
      if (token) opts.headers['Authorization'] = 'Bearer ' + token;
      if (body) opts.body = JSON.stringify(body);
      const res = await fetch(path, opts);
      const data = await res.json().catch(() => ({}));
      if (!res.ok) {
        const err = new Error(data.error || ('HTTP ' + res.status));
        err.status = res.status;
        throw err;
      }
      return data;
    }

    async function login() {
      const errEl = document.getElementById('login-err');
      errEl.classList.add('hidden');
      try {
        const username = document.getElementById('l-user').value.trim();
        const password = document.getElementById('l-pass').value;
        const data = await api('/auth/login', 'POST', { username, password });
        if (!data.user || data.user.role !== 'admin') {
          throw new Error('هذا الحساب ليس لديه صلاحية أدمن');
        }
        token = data.token;
        sessionStorage.setItem('globe_admin_token', token);
        showDash(data.user);
      } catch (e) {
        errEl.textContent = e.message;
        errEl.classList.remove('hidden');
      }
    }

    function logout() {
      token = '';
      sessionStorage.removeItem('globe_admin_token');
      document.getElementById('dash-view').classList.add('hidden');
      document.getElementById('admin-actions').classList.add('hidden');
      document.getElementById('login-view').classList.remove('hidden');
    }

    async function showDash(user) {
      document.getElementById('login-view').classList.add('hidden');
      document.getElementById('dash-view').classList.remove('hidden');
      document.getElementById('admin-actions').classList.remove('hidden');
      document.getElementById('admin-name').textContent = 'ADMIN: ' + user.username;
      await loadUsers();
    }

    async function loadUsers() {
      try {
        const q = (document.getElementById('search-q').value || '').trim();
        const url = '/admin/users?limit=200' + (q ? '&q=' + encodeURIComponent(q) : '');
        const data = await api(url);
        allUsers = data.users || [];
        const s = data.stats || {};
        document.getElementById('s-total').textContent = s.total ?? allUsers.length;
        document.getElementById('s-active').textContent = s.active ?? 0;
        document.getElementById('s-free').textContent = s.free ?? 0;
        document.getElementById('s-pro').textContent = s.pro ?? 0;
        document.getElementById('s-ultra').textContent = s.ultra ?? 0;
        renderUsers();
      } catch (e) {
        toast('خطأ: ' + e.message);
        if (e.status === 401 || e.status === 403) logout();
      }
    }

    function esc(s) {
      return String(s || '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
    }

    function renderUsers() {
      const filtered = allUsers.filter(u => {
        if (currentFilter === 'suspended') return !u.isActive;
        if (currentFilter !== 'all') return u.plan === currentFilter;
        return true;
      });
      const box = document.getElementById('user-list');
      if (!filtered.length) {
        box.innerHTML = '<div class="card" style="text-align:center;color:var(--muted)">لا يوجد مستخدمين مطابقين</div>';
        return;
      }
      box.innerHTML = filtered.map(u => {
        const planClass = u.plan === 'ultra' ? 'b-ultra' : (u.plan === 'pro' ? 'b-pro' : 'b-free');
        const planLabel = u.plan === 'ultra' ? 'ULTRA • كل الصلاحيات + Live TV' : (u.plan === 'pro' ? 'PRO • 15 بروفايدر + Cast' : 'FREE • 2 بروفايدرز');
        const isAdmin = u.role === 'admin';
        const controlsHtml = isAdmin
          ? '<div class="controls"><span class="meta">حساب أدمن — يملك كل صلاحيات Ultra مدى الحياة</span></div>'
          : \`
          <div class="controls">
            <select id="plan-\${u.id}">
              <option value="free" \${u.plan==='free'?'selected':''}>Free (2 بروفايدرز)</option>
              <option value="pro" \${u.plan==='pro'?'selected':''}>Pro (15 بروفايدر + Cast)</option>
              <option value="ultra" \${u.plan==='ultra'?'selected':''}>Ultra (الكل + Live TV + Downloads)</option>
            </select>
            <select id="dur-\${u.id}">
              <option value="0" \${(!u.planExpiresAt || u.planExpiresAt<=0)?'selected':''}>مدى الحياة (Lifetime)</option>
              <option value="30" \${(u.planExpiresAt>0)?'selected':''}>30 يوم (شهر)</option>
              <option value="90">90 يوم (3 شهور)</option>
              <option value="365">365 يوم (سنة)</option>
            </select>
            <button type="button" class="primary" data-action="save-plan" data-uid="\${u.id}">حفظ الباقة</button>
            <button type="button" data-action="toggle-status" data-uid="\${u.id}" data-active="\${u.isActive ? '0' : '1'}">\${u.isActive ? 'إيقاف الحساب' : 'تفعيل الحساب'}</button>
            <button type="button" class="danger" data-action="delete-user" data-uid="\${u.id}" data-uname="\${esc(u.username)}">حذف</button>
          </div>\`;
        return \`
        <div class="user-card">
          <div class="user-head">
            <div>
              <div class="uname">\${esc(u.username)} <span style="font-weight:400;color:var(--muted);font-size:13px;">(\${esc(u.displayName)})</span></div>
              <div class="meta">الصلاحية: \${esc(fmtExpiry(u))} • آخر دخول: \${fmtDate(u.lastLoginAt)} • التسجيل: \${fmtDate(u.createdAt)}</div>
            </div>
            <div class="badges">
              <span class="badge \${planClass}">\${planLabel}</span>
              \${isAdmin ? '<span class="badge b-admin">ADMIN</span>' : ''}
              \${!u.isActive ? '<span class="badge b-off">موقوف</span>' : ''}
            </div>
          </div>
          \${controlsHtml}
        </div>\`;
      }).join('');
    }

    // Safe delegated event listeners (zero inline JS string interpolation -> eliminates DOM XSS)
    document.getElementById('login-form').addEventListener('submit', e => {
      e.preventDefault();
      login();
    });
    document.getElementById('btn-refresh').addEventListener('click', () => loadUsers());
    document.getElementById('btn-logout').addEventListener('click', () => logout());
    document.getElementById('search-q').addEventListener('input', () => {
      clearTimeout(searchTimer);
      searchTimer = setTimeout(() => loadUsers(), 280);
    });
    document.getElementById('filter-chips').addEventListener('click', e => {
      const btn = e.target.closest('button[data-filter]');
      if (!btn) return;
      currentFilter = btn.dataset.filter;
      document.querySelectorAll('#filter-chips button').forEach(b => b.classList.remove('active-chip'));
      btn.classList.add('active-chip');
      renderUsers();
    });
    document.getElementById('user-list').addEventListener('click', async e => {
      const btn = e.target.closest('button[data-action]');
      if (!btn) return;
      const action = btn.dataset.action;
      const uid = Number(btn.dataset.uid);
      if (action === 'save-plan') {
        const plan = document.getElementById('plan-' + uid).value;
        const durationDays = Number(document.getElementById('dur-' + uid).value || 0);
        try {
          await api('/admin/users/plan', 'POST', { userId: uid, plan, durationDays });
          toast('✓ تم تحديث الباقة بنجاح');
          await loadUsers();
        } catch (err) { toast('خطأ: ' + err.message); }
      } else if (action === 'toggle-status') {
        const isActive = btn.dataset.active === '1';
        try {
          await api('/admin/users/status', 'POST', { userId: uid, isActive });
          toast(isActive ? '✓ تم تفعيل الحساب' : '✓ تم إيقاف الحساب');
          await loadUsers();
        } catch (err) { toast('خطأ: ' + err.message); }
      } else if (action === 'delete-user') {
        const uname = btn.dataset.uname || '';
        if (!confirm('تأكيد حذف الحساب: ' + uname + '؟')) return;
        try {
          await api('/admin/users/delete', 'POST', { userId: uid });
          toast('✓ تم حذف الحساب');
          await loadUsers();
        } catch (err) { toast('خطأ: ' + err.message); }
      }
    });

    (async function boot() {
      if (!token) return;
      try {
        const me = await api('/auth/me');
        if (me.user && me.user.role === 'admin') showDash(me.user);
        else logout();
      } catch { logout(); }
    })();
  </script>
</body>
</html>`;
}
