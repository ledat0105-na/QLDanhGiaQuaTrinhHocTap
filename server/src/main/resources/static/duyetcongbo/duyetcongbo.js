/* Giao diện độc lập cho phân hệ Duyệt & Công bố bảng điểm (TRA-01, TRA-02, TRA-03 - Trương Văn Trà) */
const $ = (s) => document.querySelector(s);
const state = {
  auth: null, activeTab: "tra01", selectedSheetId: null,
  statusFilter: "CHO_DUYET", passThreshold: "", toastTimer: null
};

const tabTitles = {
  tra01: "TRA-01 · Hàng chờ duyệt & Trả lại bảng điểm",
  tra02: "TRA-02 · Công bố bản đã duyệt & Lịch sử phiên bản",
  tra03: "TRA-03 · Thống kê điểm theo lớp, học kỳ",
  student: "Kết quả học phần đã công bố"
};

function esc(value) {
  return String(value ?? "").replace(/[&<>"']/g, c => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"
  }[c]));
}

function notify(msg, isError = false) {
  const toast = $("#toast");
  toast.textContent = msg;
  toast.classList.toggle("error", isError);
  toast.classList.remove("hidden");
  clearTimeout(state.toastTimer);
  state.toastTimer = setTimeout(() => toast.classList.add("hidden"), 3800);
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (state.auth?.token) headers.Authorization = `Bearer ${state.auth.token}`;
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  const res = await fetch(path, {
    ...options,
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body)
  });
  if (res.status === 401 && path !== "/api/auth/login") signOut(false);
  const text = await res.text();
  let data = null;
  if (text) { try { data = JSON.parse(text); } catch { data = text; } }
  if (!res.ok) throw new Error(data?.message || data?.detail || `Yêu cầu lỗi (${res.status}).`);
  return data;
}

function fmtTime(val) { return val ? String(val).replace("T", " ").slice(0, 16) : "—"; }

function statusPill(status) {
  const cls = status === "DA_CONG_BO" ? "good"
    : status === "DA_DUYET" ? "info"
    : status === "TRA_LAI" ? "bad" : "wait";
  return `<span class="pill ${cls}">${esc(status)}</span>`;
}

function table(headers, rows) {
  if (!rows.length) return '<div class="empty">Chưa có dữ liệu.</div>';
  return `<div class="table-wrap"><table><thead><tr>${headers.map(h => `<th>${esc(h)}</th>`).join("")}</tr></thead><tbody>${rows.join("")}</tbody></table></div>`;
}

function kpiStrip(cards) {
  return `<div class="kpi-grid">${cards.map(c =>
    `<div class="kpi-card ${c.tone || ""}"><div class="kpi-label">${esc(c.label)}</div><div class="kpi-value">${esc(c.value)}</div></div>`
  ).join("")}</div>`;
}

function isAcademicOffice() {
  return ["NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO"].includes(state.auth?.role);
}

function showLogin() {
  $("#app-screen").classList.add("hidden");
  $("#login-screen").classList.remove("hidden");
  $("#username").focus();
}

function showApp(auth) {
  state.auth = auth;
  sessionStorage.setItem("internship-token", auth.token);
  $("#login-screen").classList.add("hidden");
  $("#app-screen").classList.remove("hidden");
  $("#user-badge").textContent = `${auth.name} · ${auth.role}`;

  const menu = $("#menu");
  if (auth.role === "SINH_VIEN") {
    menu.innerHTML = '<button data-tab="student">Kết quả đã công bố của tôi</button>';
    state.activeTab = "student";
  } else {
    menu.innerHTML = [
      '<button data-tab="tra01">TRA-01 · Hàng chờ duyệt</button>',
      '<button data-tab="tra02">TRA-02 · Công bố &amp; Lịch sử</button>',
      '<button data-tab="tra03">TRA-03 · Thống kê lớp &amp; học kỳ</button>'
    ].join("");
    if (state.activeTab === "student") state.activeTab = "tra01";
  }
  menu.querySelectorAll("button").forEach(b => b.addEventListener("click", () => openTab(b.dataset.tab)));
  openTab(state.activeTab);
}

async function signOut(callServer = true) {
  if (callServer && state.auth?.token) { try { await api("/api/auth/logout", { method: "POST" }); } catch {} }
  state.auth = null;
  sessionStorage.removeItem("internship-token");
  showLogin();
}

async function openTab(tab) {
  state.activeTab = tab;
  $("#page-title").textContent = tabTitles[tab] || "Duyệt & Công bố";
  document.querySelectorAll("#menu button").forEach(b => b.classList.toggle("active", b.dataset.tab === tab));
  const content = $("#content");
  content.innerHTML = '<div class="empty">Đang tải…</div>';
  try {
    if (tab === "tra01") await renderTra01(content);
    else if (tab === "tra02") await renderTra02(content);
    else if (tab === "tra03") await renderTra03(content);
    else await renderStudentResults(content);
  } catch (err) {
    content.innerHTML = `<div class="card empty">${esc(err.message)}</div>`;
  }
}

// ==================== TRA-01: HÀNG CHỜ DUYỆT & TRẢ LẠI ====================

async function renderTra01(root) {
  const sheets = await api(`/api/duyet-cong-bo/hang-cho?status=${encodeURIComponent(state.statusFilter)}`);
  if (sheets.length && !sheets.some(s => s.id === state.selectedSheetId)) {
    state.selectedSheetId = sheets[0].id;
  } else if (!sheets.length) {
    state.selectedSheetId = null;
  }
  let detail = null;
  if (state.selectedSheetId) {
    detail = await api(`/api/duyet-cong-bo/bang-diem/${state.selectedSheetId}`);
  }

  root.innerHTML = `<div class="page-intro">
      <h2>TRA-01 · Hàng chờ duyệt bảng điểm</h2>
      <p>Chỉ Phòng Đào tạo được duyệt bản ở trạng thái <b>CHO_DUYET</b>; khi trả lại bắt buộc nhập lý do.</p>
    </div>
    <div class="card">
      <div class="form-grid">
        <label>Lọc theo trạng thái
          <select id="tra01-status">
            ${["CHO_DUYET", "DA_DUYET", "TRA_LAI", "DA_CONG_BO", "ALL"].map(st =>
              `<option value="${st}" ${st === state.statusFilter ? "selected" : ""}>${st}</option>`
            ).join("")}
          </select>
        </label>
      </div>
    </div>
    <div class="card">
      <h3>Danh sách bảng điểm (${sheets.length})</h3>
      ${table(["Mã", "Lớp học phần", "Học kỳ", "Phiên bản", "Giảng viên", "Số SV / ĐTB", "Trạng thái", "Thao tác"], sheets.map(s => {
        const actions = [`<button class="secondary" data-view-sheet="${s.id}">Chi tiết</button>`];
        if (isAcademicOffice() && s.status === "CHO_DUYET") {
          actions.push(`<button class="success" data-approve-sheet="${s.id}">Duyệt</button>`);
          actions.push(`<button class="danger" data-return-sheet="${s.id}">Trả lại</button>`);
        }
        return `<tr class="${s.id === state.selectedSheetId ? "selected-row" : ""}">
          <td>#${s.id}</td>
          <td><b>${esc(s.classCode)}</b><div class="hint">${esc(s.courseCode)} · ${esc(s.courseName)}</div></td>
          <td>${esc(s.semesterCode)}</td>
          <td>v${s.version}</td>
          <td>${esc(s.teacherName)}<div class="hint">Gửi lúc: ${fmtTime(s.submittedAt)}</div></td>
          <td>${s.gradedCount}/${s.studentCount} · TB: <b>${esc(s.averageScore ?? "—")}</b></td>
          <td>${statusPill(s.status)}${s.returnReason ? `<div class="hint">Lý do: ${esc(s.returnReason)}</div>` : ""}</td>
          <td><div class="row-actions">${actions.join("")}</div></td>
        </tr>`;
      }))}
    </div>
    ${detail ? renderSheetDetailCard(detail) : ""}`;

  $("#tra01-status")?.addEventListener("change", async e => {
    state.statusFilter = e.target.value;
    state.selectedSheetId = null;
    await renderTra01(root);
  });
  root.querySelectorAll("[data-view-sheet]").forEach(b => b.addEventListener("click", async () => {
    state.selectedSheetId = Number(b.dataset.viewSheet);
    await renderTra01(root);
  }));
  root.querySelectorAll("[data-approve-sheet]").forEach(b => b.addEventListener("click", async () => {
    const id = Number(b.dataset.approveSheet);
    const note = prompt("Ghi chú duyệt bảng điểm (tùy chọn):") ?? "";
    try {
      await api(`/api/duyet-cong-bo/bang-diem/${id}/duyet`, { method: "POST", body: { note } });
      notify("Phòng Đào tạo đã duyệt bảng điểm.");
      await renderTra01(root);
    } catch (err) { notify(err.message, true); }
  }));
  root.querySelectorAll("[data-return-sheet]").forEach(b => b.addEventListener("click", async () => {
    const id = Number(b.dataset.returnSheet);
    const reason = prompt("Nhập lý do trả lại bảng điểm (bắt buộc):");
    if (reason === null) return;
    try {
      await api(`/api/duyet-cong-bo/bang-diem/${id}/tra-lai`, { method: "POST", body: { reason } });
      notify("Đã trả lại bảng điểm kèm lý do cho giảng viên.");
      await renderTra01(root);
    } catch (err) { notify(err.message, true); }
  }));
}

function renderSheetDetailCard(detail) {
  const s = detail.summary;
  const comps = detail.components || [];
  const rows = detail.rows || [];
  const hist = detail.history || [];
  return `<div class="card">
    <h3>Chi tiết bảng điểm #${s.id} · ${esc(s.classCode)} (Phiên bản v${s.version})</h3>
    <div class="meta-row">
      <span><b>Trạng thái:</b> ${statusPill(s.status)}</span>
      <span><b>Người gửi:</b> ${esc(s.submittedByName)} (${fmtTime(s.submittedAt)})</span>
      <span><b>Người duyệt:</b> ${esc(s.approvedByName || "Chưa duyệt")} (${fmtTime(s.approvedAt)})</span>
      <span><b>Người công bố:</b> ${esc(s.publishedByName || "Chưa công bố")} (${fmtTime(s.publishedAt)})</span>
    </div>
    <div class="mt-sm">
      <b>Cơ cấu điểm bảo toàn:</b> ${comps.map(c => `<span class="pill info">${esc(c.name)}: ${esc(c.weight)}% (tối đa ${esc(c.maxScore)})</span>`).join(" ")}
    </div>
    <div class="mt-sm">
      ${table(["MSSV", "Họ tên", ...comps.map(c => `${c.name} (${c.weight}%)`), "Điểm tổng", "Nhận xét"], rows.map(r =>
        `<tr>
          <td>${esc(r.studentCode)}</td>
          <td>${esc(r.fullName)}</td>
          ${comps.map((_, idx) => `<td>${esc(r.componentScores?.[idx] ?? "—")}</td>`).join("")}
          <td><b>${esc(r.totalScore ?? "—")}</b></td>
          <td>${esc(r.comment || "")}</td>
        </tr>`
      ))}
    </div>
    <h3 class="mt-sm">Lịch sử thao tác phiên bản</h3>
    ${table(["Thời gian", "Phiên bản", "Hành động", "Chuyển trạng thái", "Người thực hiện", "Lý do / Ghi chú"], hist.map(h =>
      `<tr><td>${fmtTime(h.timestamp)}</td><td>v${h.version}</td><td>${esc(h.action)}</td><td>${esc(h.oldStatus)} → ${esc(h.newStatus)}</td><td>${esc(h.actorName)}</td><td>${esc(h.reason || "")}</td></tr>`
    ))}
  </div>`;
}

// ==================== TRA-02: CÔNG BỐ & LỊCH SỬ PHIÊN BẢN ====================

async function renderTra02(root) {
  const [approved, published] = await Promise.all([
    api("/api/duyet-cong-bo/hang-cho?status=DA_DUYET"),
    api("/api/duyet-cong-bo/cong-bo")
  ]);

  root.innerHTML = `<div class="page-intro">
      <h2>TRA-02 · Công bố bản đã duyệt &amp; Lịch sử phiên bản</h2>
      <p>Chỉ công bố bảng điểm đã ở trạng thái <b>DA_DUYET</b>; bảo toàn nguyên vẹn trọng số, điểm, phiên bản, người và thời điểm thao tác.</p>
    </div>
    <div class="card">
      <h3>Bảng điểm đã duyệt — Chờ công bố (${approved.length})</h3>
      ${table(["Mã", "Lớp học phần", "Phiên bản", "Người duyệt", "Số SV / ĐTB", "Thao tác"], approved.map(s =>
        `<tr>
          <td>#${s.id}</td>
          <td><b>${esc(s.classCode)}</b> · ${esc(s.courseName)}</td>
          <td>v${s.version}</td>
          <td>${esc(s.approvedByName)}<div class="hint">${fmtTime(s.approvedAt)}</div></td>
          <td>${s.gradedCount}/${s.studentCount} · TB: <b>${esc(s.averageScore ?? "—")}</b></td>
          <td><div class="row-actions">
            ${isAcademicOffice() ? `<button class="success" data-publish-sheet="${s.id}">Công bố chính thức</button>` : '<span class="hint">Chỉ Phòng Đào tạo công bố</span>'}
          </div></td>
        </tr>`
      ))}
    </div>
    <div class="card">
      <h3>Các phiên bản đã công bố chính thức (${published.length})</h3>
      ${table(["Mã", "Lớp / Học kỳ", "Phiên bản", "Người công bố & Thời điểm", "Số SV / ĐTB", "Lịch sử gần nhất"], published.map(d => {
        const s = d.summary;
        const last = d.history?.[d.history.length - 1];
        return `<tr>
          <td>#${s.id}</td>
          <td><b>${esc(s.classCode)}</b> · ${esc(s.semesterCode)}<div class="hint">${esc(s.courseName)}</div></td>
          <td><span class="pill good">v${s.version}</span></td>
          <td>${esc(s.publishedByName)}<div class="hint">${fmtTime(s.publishedAt)}</div></td>
          <td>${s.gradedCount}/${s.studentCount} · TB: <b>${esc(s.averageScore ?? "—")}</b></td>
          <td>${last ? `${esc(last.action)} (${esc(last.actorName)} · ${fmtTime(last.timestamp)})` : "—"}</td>
        </tr>`;
      }))}
    </div>`;

  root.querySelectorAll("[data-publish-sheet]").forEach(b => b.addEventListener("click", async () => {
    const id = Number(b.dataset.publishSheet);
    const note = prompt("Ghi chú công bố phiên bản chính thức (tùy chọn):") ?? "";
    try {
      await api(`/api/duyet-cong-bo/bang-diem/${id}/cong-bo`, { method: "POST", body: { note } });
      notify("Đã công bố bảng điểm chính thức và lưu lịch sử.");
      await renderTra02(root);
    } catch (err) { notify(err.message, true); }
  }));
}

// ==================== TRA-03: THỐNG KÊ THEO LỚP & HỌC KỲ ====================

async function renderTra03(root) {
  const q = state.passThreshold !== "" ? `?passThreshold=${encodeURIComponent(state.passThreshold)}` : "";
  const report = await api(`/api/duyet-cong-bo/thong-ke${q}`);
  const hasThreshold = report.passThreshold !== null && report.passThreshold !== undefined;

  const totalStudents = (report.semesters || []).reduce((acc, s) => acc + s.totalStudents, 0);
  const totalGraded = (report.semesters || []).reduce((acc, s) => acc + s.gradedCount, 0);
  const totalUngraded = (report.semesters || []).reduce((acc, s) => acc + s.ungradedCount, 0);

  root.innerHTML = `<div class="page-intro">
      <h2>TRA-03 · Thống kê điểm theo lớp, học kỳ</h2>
      <p>Số sinh viên có / chưa có kết quả đối chiếu trực tiếp với danh sách lớp đang học; <b>chỉ tính tỷ lệ đạt khi có ngưỡng đạt</b>.</p>
    </div>
    <form id="tra03-filter" class="card">
      <div class="form-grid">
        <label>Ngưỡng đạt thang 10 (để trống = không tính tỷ lệ đạt)
          <input id="tra03-threshold" type="number" step="0.1" min="0" max="10" placeholder="Ví dụ: 5.0 (để trống nếu chưa chốt ngưỡng)" value="${esc(state.passThreshold)}">
        </label>
        <div class="form-actions">
          <button type="submit">Cập nhật thống kê</button>
          <button type="button" id="tra03-clear" class="secondary">Xóa ngưỡng</button>
        </div>
      </div>
    </form>
    ${kpiStrip([
      { label: "Tổng SV trong lớp", value: totalStudents, tone: "accent" },
      { label: "Đã có kết quả công bố", value: totalGraded, tone: "good" },
      { label: "Chưa có kết quả", value: totalUngraded, tone: totalUngraded > 0 ? "wait" : "" },
      { label: "Ngưỡng đạt áp dụng", value: hasThreshold ? `${report.passThreshold} / 10` : "Chưa đặt ngưỡng" }
    ])}
    <div class="card">
      <h3>Thống kê tổng hợp theo học kỳ</h3>
      ${table(["Học kỳ", "Số lớp (đã công bố)", "Tổng SV", "Có KQ / Chưa có KQ", "Điểm TB", "Tỷ lệ đạt"], (report.semesters || []).map(s =>
        `<tr>
          <td><b>${esc(s.semesterCode)}</b> · ${esc(s.semesterName)}</td>
          <td>${s.publishedClasses} / ${s.totalClasses} lớp</td>
          <td>${s.totalStudents}</td>
          <td><span class="pill good">${s.gradedCount} có KQ</span> <span class="pill wait">${s.ungradedCount} chưa có</span></td>
          <td><b>${esc(s.averageScore ?? "—")}</b></td>
          <td>${hasThreshold ? (s.passRate != null ? `<b>${esc(s.passRate)}%</b> (${s.passedCount} đạt / ${s.failedCount} chưa đạt)` : "—") : '<span class="hint">Chỉ tính khi có ngưỡng</span>'}</td>
        </tr>`
      ))}
    </div>
    <div class="card">
      <h3>Thống kê chi tiết theo từng lớp học phần</h3>
      ${table(["Lớp học phần", "Học kỳ", "Bản công bố", "Tổng SV", "Có / Chưa có KQ", "TB (Min–Max)", "Phổ điểm (G/K/TB/Y/Kém)", "Tỷ lệ đạt"], (report.classes || []).map(c =>
        `<tr>
          <td><b>${esc(c.classCode)}</b><div class="hint">${esc(c.courseCode)} · ${esc(c.teacherName)}</div></td>
          <td>${esc(c.semesterCode)}</td>
          <td>${c.publishedVersion ? `<span class="pill good">v${c.publishedVersion}</span><div class="hint">${fmtTime(c.publishedAt)}</div>` : '<span class="pill wait">Chưa công bố</span>'}</td>
          <td>${c.totalStudents}</td>
          <td><b>${c.gradedCount}</b> / ${c.ungradedCount}</td>
          <td><b>${esc(c.averageScore ?? "—")}</b>${c.minScore != null ? `<div class="hint">${esc(c.minScore)} – ${esc(c.maxScore)}</div>` : ""}</td>
          <td>${c.excellentCount} / ${c.goodCount} / ${c.averageCount} / ${c.weakCount} / ${c.poorCount}</td>
          <td>${hasThreshold ? (c.passRate != null ? `<b>${esc(c.passRate)}%</b> (${c.passedCount}/${c.gradedCount})` : "—") : '<span class="hint">Chưa có ngưỡng</span>'}</td>
        </tr>`
      ))}
    </div>`;

  $("#tra03-filter")?.addEventListener("submit", async e => {
    e.preventDefault();
    state.passThreshold = $("#tra03-threshold").value.trim();
    await renderTra03(root);
  });
  $("#tra03-clear")?.addEventListener("click", async () => {
    state.passThreshold = "";
    await renderTra03(root);
  });
}

// ==================== SINH VIÊN TRA CỨU ĐIỂM CÔNG BỐ ====================

async function renderStudentResults(root) {
  const rows = await api("/api/duyet-cong-bo/sinh-vien/ket-qua");
  root.innerHTML = `<div class="page-intro">
      <h2>Kết quả học phần đã công bố</h2>
      <p>Chỉ hiển thị điểm chính thức của riêng bạn từ các bảng điểm đã được Phòng Đào tạo công bố.</p>
    </div>
    <div class="card">
      ${table(["Học kỳ", "Lớp / Học phần", "Phiên bản", "Điểm thành phần", "Điểm tổng", "Nhận xét", "Công bố lúc"], rows.map(r =>
        `<tr>
          <td>${esc(r.semesterCode)}</td>
          <td><b>${esc(r.classCode)}</b><div class="hint">${esc(r.courseCode)} · ${esc(r.courseName)} (${r.credits} TC)</div></td>
          <td><span class="pill good">v${r.version}</span></td>
          <td>${(r.components || []).map((c, idx) => `<div>${esc(c.name)} (${esc(c.weight)}%): <b>${esc(r.componentScores?.[idx] ?? "—")}</b></div>`).join("")}</td>
          <td><b>${esc(r.totalScore)}</b></td>
          <td>${esc(r.comment || "")}</td>
          <td>${fmtTime(r.publishedAt)}<div class="hint">${esc(r.publishedByName)}</div></td>
        </tr>`
      ))}
    </div>`;
}

$("#toggle-password").addEventListener("click", () => {
  const input = $("#password");
  const show = input.type === "password";
  input.type = show ? "text" : "password";
  $("#toggle-password").textContent = show ? "Ẩn" : "Hiện";
});
$("#login-form").addEventListener("submit", async e => {
  e.preventDefault();
  const btn = e.currentTarget.querySelector("button[type=submit]");
  btn.disabled = true;
  try {
    const auth = await api("/api/auth/login", { method: "POST", body: { username: $("#username").value.trim(), password: $("#password").value } });
    $("#password").value = "";
    showApp(auth);
  } catch (err) {
    $("#password").value = "";
    notify(err.message || "Đăng nhập thất bại.", true);
  } finally { btn.disabled = false; }
});
$("#logout").addEventListener("click", () => signOut());

(async function boot() {
  const token = sessionStorage.getItem("internship-token");
  if (!token) { showLogin(); return; }
  state.auth = { token };
  try { showApp(await api("/api/auth/me")); } catch { signOut(false); }
})();
