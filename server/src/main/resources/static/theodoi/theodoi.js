/* Giao diện độc lập cho phân hệ Theo dõi & Đánh giá (TD-01, TD-02, TD-03 - Trương Văn Trà) */
const $ = (selector) => document.querySelector(selector);
const state = { auth: null, activeTab: "td01", dossierId: null, toastTimer: null };

const tabTitles = {
  td01: "TD-01 · Lịch biểu, Nhật ký & Chuyên cần",
  td02: "TD-02 · Giám sát tiến độ & Sự cố",
  td03: "TD-03 · Hai phiếu đánh giá & Công nhận kết quả"
};

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, c => ({
    "&": "&amp;", "<": "&lt;", ">": "&gt;", "\"": "&quot;", "'": "&#39;"
  }[c]));
}

function notify(message, isError = false) {
  const toast = $("#toast");
  toast.textContent = message;
  toast.classList.toggle("error", isError);
  toast.classList.toggle("success", !isError);
  toast.setAttribute("aria-live", isError ? "assertive" : "polite");
  toast.classList.remove("hidden");
  clearTimeout(state.toastTimer);
  state.toastTimer = setTimeout(() => toast.classList.add("hidden"), 3800);
}

function requestText(title, message, label, optional = false) {
  return new Promise(resolve => {
    const host = $("#dialog-host");
    host.innerHTML = `<div class="dialog-backdrop"><section class="dialog-card" role="dialog" aria-modal="true" aria-labelledby="dialog-title">
      <header class="dialog-header"><div><span class="eyebrow">XÁC NHẬN THAO TÁC</span><h2 id="dialog-title">${escapeHtml(title)}</h2></div><button type="button" class="icon-button" data-dialog-cancel aria-label="Đóng">×</button></header>
      <div class="dialog-body"><p class="dialog-copy">${escapeHtml(message)}</p><label class="dialog-field">${escapeHtml(label)}<textarea data-dialog-input rows="4" maxlength="4000" placeholder="Nhập nội dung…"></textarea><span class="dialog-validation hidden">Vui lòng nhập nội dung trước khi tiếp tục.</span></label></div>
      <footer class="dialog-actions"><button type="button" class="secondary" data-dialog-cancel>Hủy</button><button type="button" data-dialog-confirm>Tiếp tục</button></footer></section></div>`;
    const backdrop = host.querySelector(".dialog-backdrop"), input = host.querySelector("[data-dialog-input]");
    let finished = false;
    const finish = value => { if (finished) return; finished = true; document.removeEventListener("keydown", onKeyDown); host.innerHTML = ""; resolve(value); };
    const onKeyDown = event => { if (event.key === "Escape") finish(null); };
    document.addEventListener("keydown", onKeyDown);
    host.querySelectorAll("[data-dialog-cancel]").forEach(button => button.addEventListener("click", () => finish(null)));
    host.querySelector("[data-dialog-confirm]").addEventListener("click", () => {
      if (!optional && !input.value.trim()) { host.querySelector(".dialog-validation").classList.remove("hidden"); input.focus(); return; }
      finish(input.value.trim());
    });
    backdrop.addEventListener("click", event => { if (event.target === backdrop) finish(null); });
    input.focus();
  });
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (state.auth?.token) headers.Authorization = `Bearer ${state.auth.token}`;
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  const response = await fetch(path, {
    ...options,
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body)
  });
  if (response.status === 401 && path !== "/api/auth/login") signOut(false);
  const text = await response.text();
  let data = null;
  if (text) { try { data = JSON.parse(text); } catch { data = text; } }
  if (!response.ok) throw new Error(data?.message || data?.detail || `Yêu cầu lỗi (${response.status}).`);
  return data;
}

function roleLabel(role) {
  return ({
    SINH_VIEN: "Sinh viên",
    GIANG_VIEN_HUONG_DAN: "Giảng viên hướng dẫn",
    NGUOI_HUONG_DAN: "Người hướng dẫn tại đơn vị",
    NGUOI_QUAN_LY_THUC_TAP: "Quản lý thực tập",
    DON_VI_THUC_TAP: "Đơn vị thực tập",
    NGUOI_TIEP_NHAN: "Người tiếp nhận",
    NHAN_VIEN_DAO_TAO: "Phòng Đào tạo",
    PHO_PHONG_DAO_TAO: "Phó phòng Đào tạo",
    GIAO_VU: "Giáo vụ Khoa",
    NHAN_VIEN_CTSV: "Phòng CTSV",
    PHO_PHONG_CTSV: "Phó phòng CTSV",
    PHO_KHOA: "Phó khoa",
    TRUONG_KHOA: "Trưởng khoa",
    BAN_GIAM_HIEU: "Ban Giám hiệu",
    QUAN_TRI: "Quản trị viên"
  })[role] || role;
}

const statusLabels = {
  DU_KIEN:"Dự kiến",DANG_THUC_HIEN:"Đang thực hiện",HOAN_THANH:"Hoàn thành",HUY:"Đã hủy",QUA_HAN:"Quá hạn",
  CHO_XAC_NHAN:"Chờ xác nhận",DA_XAC_NHAN:"Đã xác nhận",CO_MAT:"Có mặt",VANG_CO_PHEP:"Vắng có phép",
  VANG_KHONG_PHEP:"Vắng không phép",CHO_GHI_NHAN:"Chờ ghi nhận",DA_GHI_NHAN:"Đã ghi nhận",DA_NOP:"Đã nộp",
  TRA_LAI:"Cần chỉnh sửa",CHO_PHE_DUYET_KHOA:"Chờ Khoa phê duyệt",DAT:"Đạt",KHONG_DAT:"Chưa đạt",
  CHUA_CO:"Chưa có dữ liệu",CHUA_XAC_NHAN:"Chưa xác nhận",MO:"Mới ghi nhận",DANG_XU_LY:"Đang xử lý",DA_XU_LY:"Đã xử lý",
  SU_CO:"Sự cố",GIAM_SAT:"Giám sát"
};
const statusLabel = value => statusLabels[value] || (value ? value.replaceAll("_", " ") : "Chưa xác định");
const actionLabels = {
  TAO_LICH_BIEU:"Lập lịch biểu",CAP_NHAT_LICH_BIEU:"Cập nhật lịch biểu",GHI_NHAT_KY:"Ghi nhật ký",
  CAP_NHAT_NHAT_KY:"Cập nhật nhật ký",XAC_NHAN_NHAT_KY:"Xác nhận nhật ký",GIAM_SAT_SU_CO:"Ghi nhận sự cố",
  CAP_NHAT_SU_CO:"Cập nhật sự cố",CAU_HINH_TIEU_CHI:"Cấu hình tiêu chí",LAP_PHIEU_NHAN_XET:"Lập phiếu nhận xét",
  LAP_PHIEU_DIEM:"Lập phiếu điểm",CHAM_DIEM:"Chấm điểm",DON_VI_XAC_NHAN:"Đơn vị xác nhận",
  RA_SOAT_CHUYEN_MON:"Khoa rà soát",KHOA_PHE_DUYET:"Trưởng khoa duyệt",KHOA_TRA_LAI:"Trả lại chỉnh sửa",
  DAO_TAO_GHI_NHAN:"Phòng Đào tạo ghi nhận"
};
const actionLabel = value => actionLabels[value] || (value ? value.replaceAll("_", " ") : "Thao tác");

function fmtDateTime(value) {
  return value ? String(value).replace("T", " ").slice(0, 16) : "—";
}

function pill(status) {
  const good = ["HOAN_THANH", "CO_MAT", "DA_XU_LY", "DA_NOP", "DA_XAC_NHAN", "DA_GHI_NHAN", "DAT", "CHO_GHI_NHAN"];
  const bad = ["HUY", "VANG_KHONG_PHEP", "MO", "TRA_LAI", "KHONG_DAT", "QUA_HAN"];
  const cls = good.includes(status) ? "good" : bad.includes(status) ? "bad" : "wait";
  return `<span class="pill ${cls}">${escapeHtml(statusLabel(status || "CHUA_CO"))}</span>`;
}

function intro(title, description) {
  return `<div class="page-intro"><h2>${escapeHtml(title)}</h2><p>${escapeHtml(description)}</p></div>`;
}

function table(headers, rows) {
  if (!rows.length) return '<div class="empty">Chưa có dữ liệu.</div>';
  return `<div class="table-wrap"><table><thead><tr>${headers.map(h => `<th>${escapeHtml(h)}</th>`).join("")}</tr></thead><tbody>${rows.join("")}</tbody></table></div>`;
}

function kpiStrip(cards) {
  return `<div class="kpi-grid">${cards.map(c =>
    `<div class="kpi-card ${c.tone || ""}"><div class="kpi-label">${escapeHtml(c.label)}</div><div class="kpi-value">${escapeHtml(c.value)}</div></div>`
  ).join("")}</div>`;
}

function pickDossierId(items) {
  if (!items.length) { state.dossierId = null; return null; }
  if (!items.some(i => i.dossierId === state.dossierId)) state.dossierId = items[0].dossierId;
  return state.dossierId;
}

function dossierSelectorHtml(items, selectedId) {
  return `<div class="card"><div class="form-grid">
    <label class="wide">Chọn hồ sơ thực tập
      <select id="td-dossier-select">${items.map(i =>
        `<option value="${i.dossierId}" ${i.dossierId === selectedId ? "selected" : ""}>` +
        `#${i.dossierId} · ${escapeHtml(i.studentCode)} ${escapeHtml(i.studentName)} — ${escapeHtml(i.organisationName)} (${escapeHtml(statusLabel(i.dossierStatus))})</option>`
      ).join("")}</select>
    </label>
  </div></div>`;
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
  $("#user-badge").textContent = `${auth.name} · ${roleLabel(auth.role)}`;
  openTab(state.activeTab || "td01");
}

async function signOut(callServer = true) {
  if (callServer && state.auth?.token) { try { await api("/api/auth/logout", { method: "POST" }); } catch {} }
  state.auth = null;
  sessionStorage.removeItem("internship-token");
  showLogin();
}

async function openTab(tab) {
  state.activeTab = tab;
  $("#page-title").textContent = tabTitles[tab] || tabTitles.td01;
  document.querySelectorAll("#menu button").forEach(b => b.classList.toggle("active", b.dataset.tab === tab));
  const content = $("#content");
  content.innerHTML = '<div class="empty">Đang tải…</div>';
  try {
    if (tab === "td01") await renderTd01(content);
    else if (tab === "td02") await renderTd02(content);
    else await renderTd03(content);
  } catch (err) {
    content.innerHTML = `<div class="card empty">${escapeHtml(err.message)}</div>`;
  }
}

// ==================== TD-01: LỊCH BIỂU, NHẬT KÝ & BẢNG CHUYÊN CẦN ====================

async function renderTd01(root) {
  const report = await api("/api/tracking/progress");
  const items = report.items || [];
  const selectedId = pickDossierId(items);
  if (!selectedId) {
    root.innerHTML = intro("TD-01 · Lịch biểu, Nhật ký & Chuyên cần", "Chưa có hồ sơ thực tập trong phạm vi của bạn.")
      + '<div class="card empty">Chưa có hồ sơ để theo dõi.</div>';
    return;
  }
  const current = items.find(i => i.dossierId === selectedId);
  const role = state.auth.role;
  const canManageSchedule = ["NGUOI_QUAN_LY_THUC_TAP", "NGUOI_HUONG_DAN", "DON_VI_THUC_TAP", "GIANG_VIEN_HUONG_DAN", "QUAN_TRI"].includes(role);
  const isStudent = role === "SINH_VIEN";
  const canConfirmLog = ["NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "GIANG_VIEN_HUONG_DAN"].includes(role);

  const [schedules, logsView] = await Promise.all([
    api(`/api/tracking/dossiers/${selectedId}/schedules`),
    api(`/api/tracking/dossiers/${selectedId}/logs`)
  ]);
  const att = logsView.attendance;
  const logs = logsView.logs || [];

  root.innerHTML = intro("TD-01 · Lịch biểu, Nhật ký & Bảng chuyên cần",
      "Lập lịch thực tập theo đề cương đã xác nhận, ghi nhật ký hằng ngày và tổng hợp chuyên cần không đếm trùng ngày.")
    + dossierSelectorHtml(items, selectedId)
    + `<div class="card"><h3>Thông tin thực tập &amp; Đề cương</h3>
        <div class="meta-row">
          <span><b>Sinh viên:</b> ${escapeHtml(current.studentCode)} · ${escapeHtml(current.studentName)}</span>
          <span><b>Đợt:</b> ${escapeHtml(current.roundName)}</span>
          <span><b>Thời gian:</b> ${escapeHtml(current.actualStartDate || current.roundStartDate)} → ${escapeHtml(current.actualEndDate || current.roundEndDate)}</span>
          <span><b>Đề cương:</b> ${pill(current.outlineStatus)}</span>
        </div>
      </div>`
    + (canManageSchedule ? `<form id="td-schedule-form" class="card"><h3>Lập mốc lịch biểu thực tập</h3>
        <div class="form-grid">
          <label>Từ ngày<input name="startDate" type="date" required value="${escapeHtml(current.actualStartDate || current.roundStartDate || "")}"></label>
          <label>Đến ngày<input name="endDate" type="date" required value="${escapeHtml(current.actualEndDate || current.roundEndDate || "")}"></label>
          <label>Trạng thái<select name="status">
            <option value="DU_KIEN">${statusLabel("DU_KIEN")}</option><option value="DANG_THUC_HIEN">${statusLabel("DANG_THUC_HIEN")}</option><option value="HOAN_THANH">${statusLabel("HOAN_THANH")}</option>
          </select></label>
          <label class="wide">Nhiệm vụ<input name="task" required maxlength="4000" placeholder="Ví dụ: Xây dựng API quản lý lịch biểu và nhật ký"></label>
          <label class="wide">Sản phẩm dự kiến<input name="expectedDeliverable" required maxlength="4000" placeholder="Ví dụ: Mã nguồn API + ca kiểm thử"></label>
        </div>
        <div class="form-actions"><button>Thêm mốc lịch biểu</button></div>
      </form>` : "")
    + `<div class="card"><h3>Lịch biểu thực tập (${schedules.length} mốc)</h3>
        ${table(["Mã", "Thời gian", "Nhiệm vụ", "Sản phẩm dự kiến", "Trạng thái", "Thao tác"], schedules.map(s => {
          const actions = canManageSchedule
            ? `<select data-sch-status="${s.id}">
                ${["DU_KIEN", "DANG_THUC_HIEN", "HOAN_THANH", "HUY"].map(st => `<option value="${st}" ${st === s.status ? "selected" : ""}>${statusLabel(st)}</option>`).join("")}
               </select><button data-sch-save="${s.id}">Cập nhật</button>`
            : "—";
          return `<tr>
            <td>#${s.id}</td>
            <td>${escapeHtml(s.startDate)} → ${escapeHtml(s.endDate)}${s.overdue ? '<div><span class="pill bad">QUÁ HẠN</span></div>' : ""}</td>
            <td>${escapeHtml(s.task)}</td>
            <td>${escapeHtml(s.expectedDeliverable)}</td>
            <td>${pill(s.status)}</td>
            <td><div class="row-actions">${actions}</div></td>
          </tr>`;
        }))}
      </div>`
    + `<div class="card"><h3>Bảng tổng hợp chuyên cần (chống đếm trùng ngày — KT17)</h3>
        ${kpiStrip([
          { label: "Tổng dòng nhật ký", value: att.totalEntries },
          { label: "Ngày duy nhất", value: att.totalDistinctDays, tone: "accent" },
          { label: "Ngày có mặt", value: att.presentDays, tone: "good" },
          { label: "Vắng có phép", value: att.excusedDays },
          { label: "Vắng không phép", value: att.unexcusedDays, tone: att.unexcusedDays > 0 ? "bad" : "" },
          { label: "Chờ xác nhận", value: att.pendingDays, tone: att.pendingDays > 0 ? "wait" : "" }
        ])}
        ${table(["Ngày", "Số dòng nhật ký", "Trạng thái ngày công", "Các nhiệm vụ thực hiện"], (att.dailyBreakdown || []).map(d =>
          `<tr><td>${escapeHtml(d.date)}</td><td>${d.entryCount}</td><td>${pill(d.effectiveStatus)}</td><td>${d.tasks.map(t => escapeHtml(t)).join("; ")}</td></tr>`
        ))}
      </div>`
    + (isStudent ? `<form id="td-log-form" class="card"><h3>Ghi nhật ký &amp; chuyên cần hằng ngày</h3>
        <div class="form-grid">
          <label class="wide">Mục lịch biểu<select name="scheduleId" required>${schedules.map(s =>
            `<option value="${s.id}">#${s.id} (${escapeHtml(s.startDate)} → ${escapeHtml(s.endDate)}) · ${escapeHtml(s.task)}</option>`
          ).join("")}</select></label>
          <label>Ngày thực hiện<input name="date" type="date" required value="${new Date().toISOString().slice(0, 10)}"></label>
          <label>Giờ vào<input name="checkIn" type="datetime-local"></label>
          <label>Giờ ra<input name="checkOut" type="datetime-local"></label>
          <label class="wide">Nội dung công việc<textarea name="content" required></textarea></label>
          <label class="wide">Kết quả đạt được<textarea name="result" required></textarea></label>
          <label class="wide">Minh chứng<input name="evidence" maxlength="1000" placeholder="/minh-chung/ngay-01.pdf"></label>
        </div>
        <div class="form-actions"><button ${schedules.length ? "" : "disabled"}>Lưu nhật ký</button></div>
      </form>` : "")
    + `<div class="card"><h3>Chi tiết nhật ký thực tập (${logs.length} dòng)</h3>
        ${table(["Ngày", "Mục lịch", "Nội dung & Kết quả", "Giờ vào / ra", "Chuyên cần", "Xác nhận / Nhận xét"], logs.map(l => {
          const confirmBlock = canConfirmLog
            ? `<div class="stack-sm">
                <select data-log-att="${l.id}">
                  <option value="CO_MAT" ${l.attendanceStatus === "CO_MAT" ? "selected" : ""}>${statusLabel("CO_MAT")}</option>
                  <option value="VANG_CO_PHEP" ${l.attendanceStatus === "VANG_CO_PHEP" ? "selected" : ""}>${statusLabel("VANG_CO_PHEP")}</option>
                  <option value="VANG_KHONG_PHEP" ${l.attendanceStatus === "VANG_KHONG_PHEP" ? "selected" : ""}>${statusLabel("VANG_KHONG_PHEP")}</option>
                </select>
                <input data-log-cmt="${l.id}" placeholder="Nhận xét..." value="${escapeHtml(l.comment || "")}">
                <button data-log-confirm="${l.id}">Xác nhận</button>
              </div>`
            : `<div>${escapeHtml(l.confirmedByName || "Chưa xác nhận")}</div><div class="hint">${escapeHtml(l.comment || "")}</div>`;
          return `<tr>
            <td>${escapeHtml(l.date)}</td>
            <td>#${l.scheduleId} · ${escapeHtml(l.scheduleTask)}</td>
            <td><div><b>Nội dung:</b> ${escapeHtml(l.content)}</div><div><b>Kết quả:</b> ${escapeHtml(l.result)}</div>${l.evidence ? `<div class="hint">Minh chứng: ${escapeHtml(l.evidence)}</div>` : ""}</td>
            <td>${fmtDateTime(l.checkIn)}<br>${fmtDateTime(l.checkOut)}</td>
            <td>${pill(l.attendanceStatus)}</td>
            <td>${confirmBlock}</td>
          </tr>`;
        }))}
      </div>`;

  $("#td-dossier-select")?.addEventListener("change", async e => { state.dossierId = Number(e.target.value); await renderTd01(root); });
  $("#td-schedule-form")?.addEventListener("submit", async e => {
    e.preventDefault();
    try {
      await api(`/api/tracking/dossiers/${selectedId}/schedules`, { method: "POST", body: Object.fromEntries(new FormData(e.currentTarget)) });
      notify("Đã lập mốc lịch biểu thực tập.");
      await renderTd01(root);
    } catch (err) { notify(err.message, true); }
  });
  root.querySelectorAll("[data-sch-save]").forEach(btn => btn.addEventListener("click", async () => {
    const id = Number(btn.dataset.schSave);
    const sch = schedules.find(s => s.id === id);
    const status = root.querySelector(`[data-sch-status="${id}"]`).value;
    try {
      await api(`/api/tracking/schedules/${id}`, {
        method: "PUT",
        body: { startDate: sch.startDate, endDate: sch.endDate, task: sch.task, expectedDeliverable: sch.expectedDeliverable, status }
      });
      notify("Đã cập nhật mốc lịch biểu.");
      await renderTd01(root);
    } catch (err) { notify(err.message, true); }
  }));
  $("#td-log-form")?.addEventListener("submit", async e => {
    e.preventDefault();
    const form = Object.fromEntries(new FormData(e.currentTarget));
    try {
      await api(`/api/tracking/dossiers/${selectedId}/logs`, {
        method: "POST",
        body: {
          scheduleId: Number(form.scheduleId), date: form.date, content: form.content, result: form.result,
          checkIn: form.checkIn ? `${form.checkIn}:00` : null, checkOut: form.checkOut ? `${form.checkOut}:00` : null,
          evidence: form.evidence || ""
        }
      });
      notify("Đã lưu nhật ký thực tập.");
      await renderTd01(root);
    } catch (err) { notify(err.message, true); }
  });
  root.querySelectorAll("[data-log-confirm]").forEach(btn => btn.addEventListener("click", async () => {
    const id = Number(btn.dataset.logConfirm);
    try {
      await api(`/api/tracking/logs/${id}/confirm`, {
        method: "POST",
        body: { attendanceStatus: root.querySelector(`[data-log-att="${id}"]`).value, comment: root.querySelector(`[data-log-cmt="${id}"]`).value }
      });
      notify("Đã xác nhận nhật ký và chuyên cần.");
      await renderTd01(root);
    } catch (err) { notify(err.message, true); }
  }));
}

// ==================== TD-02: GIÁM SÁT TIẾN ĐỘ & SỰ CỐ ====================

async function renderTd02(root) {
  const report = await api("/api/tracking/progress");
  const items = report.items || [];
  const selectedId = pickDossierId(items);
  const isStaff = state.auth.role !== "SINH_VIEN";

  let incidents = [], history = [], assignees = [];
  if (selectedId) {
    [incidents, history, assignees] = await Promise.all([
      api(`/api/tracking/dossiers/${selectedId}/incidents`),
      api(`/api/tracking/dossiers/${selectedId}/history`),
      api(`/api/tracking/dossiers/${selectedId}/assignees`)
    ]);
  }

  root.innerHTML = intro("TD-02 · Màn hình giám sát tiến độ & Xử lý sự cố",
      "Theo dõi quy mô hồ sơ không cộng lặp (KT25), cảnh báo mốc trễ, quản lý giám sát/sự cố và lịch sử xử lý.")
    + kpiStrip([
      { label: "Tổng hồ sơ (duy nhất)", value: report.totalDossiers, tone: "accent" },
      { label: "Đang thực tập", value: report.inProgressCount },
      { label: "Đã hoàn thành", value: report.completedCount, tone: "good" },
      { label: "Hồ sơ có mốc trễ", value: report.overdueDossierCount, tone: report.overdueDossierCount > 0 ? "bad" : "" },
      { label: "Hồ sơ có sự cố mở", value: report.openIncidentDossierCount, tone: report.openIncidentDossierCount > 0 ? "wait" : "" },
      { label: "Đã ghi nhận KQ", value: report.recordedResultCount, tone: "good" }
    ])
    + `<div class="card"><h3>Danh sách giám sát tiến độ theo hồ sơ</h3>
        ${table(["Hồ sơ", "Sinh viên", "Đơn vị", "Mốc lịch", "Chuyên cần", "Sự cố", "Đánh giá / KQ", "Cảnh báo", "Xem"], items.map(i =>
          `<tr class="${i.dossierId === selectedId ? "selected-row" : ""}">
            <td>#${i.dossierId}<div>${pill(i.dossierStatus)}</div></td>
            <td>${escapeHtml(i.studentCode)}<br>${escapeHtml(i.studentName)}</td>
            <td>${escapeHtml(i.organisationName)}</td>
            <td>${i.completedSchedules}/${i.totalSchedules}${i.overdueSchedules > 0 ? `<div><span class="pill bad">Trễ ${i.overdueSchedules}</span></div>` : ""}</td>
            <td>${i.distinctPresentDays} ngày có mặt<div class="hint">${i.totalLogEntries} dòng · ${i.pendingLogCount} chờ duyệt</div></td>
            <td>Mở: ${i.openIncidentCount} · Đang xử lý: ${i.inProgressIncidentCount}<div class="hint">Đã đóng: ${i.resolvedIncidentCount}</div></td>
            <td>NX: ${i.hasCommentSheet ? "✓" : "—"} · Điểm: ${i.hasScoreSheet ? "✓" : "—"}${i.resultStatus ? `<div>${pill(i.resultStatus)}</div>` : ""}</td>
            <td>${(i.alerts || []).length ? i.alerts.map(a => `<div><span class="pill wait">${escapeHtml(a)}</span></div>`).join("") : '<span class="pill good">Bình thường</span>'}</td>
            <td><button class="secondary" data-select-dossier="${i.dossierId}">Chi tiết</button></td>
          </tr>`
        ))}
      </div>`
    + (selectedId ? `<form id="td-incident-form" class="card"><h3>Ghi nhận giám sát / Báo sự cố — Hồ sơ #${selectedId}</h3>
        <div class="form-grid">
          <label>Loại sự kiện<select name="eventType"><option value="SU_CO">Sự cố</option><option value="GIAM_SAT">Giám sát</option></select></label>
          <label>Giao người xử lý<select name="assigneeAccountId"><option value="">— Chưa phân công —</option>${assignees.map(a => `<option value="${a.accountId}">${escapeHtml(a.fullName)} (${escapeHtml(roleLabel(a.role))})</option>`).join("")}</select></label>
          <label class="wide">Nội dung<textarea name="content" required></textarea></label>
          <label class="wide">Hướng xử lý dự kiến (tùy chọn)<textarea name="resolution"></textarea></label>
        </div>
        <div class="form-actions"><button>Ghi nhận</button></div>
      </form>
      <div class="card"><h3>Danh sách giám sát &amp; sự cố — Hồ sơ #${selectedId}</h3>
        ${table(["Mã", "Loại & Thời gian", "Người báo", "Nội dung", "Người xử lý & Hướng xử lý", "Trạng thái"], incidents.map(inc => {
          const actionHtml = isStaff
            ? `<div class="stack-sm">
                <select data-inc-assignee="${inc.id}">
                  <option value="">— Chưa giao —</option>
                  ${assignees.map(a => `<option value="${a.accountId}" ${a.accountId === inc.assigneeId ? "selected" : ""}>${escapeHtml(a.fullName)}</option>`).join("")}
                </select>
                <textarea data-inc-res="${inc.id}" placeholder="Bắt buộc nhập hướng xử lý trước khi đóng">${escapeHtml(inc.resolution || "")}</textarea>
                <div class="row-actions">
                  <select data-inc-status="${inc.id}">${["MO", "DANG_XU_LY", "DA_XU_LY"].map(st => `<option value="${st}" ${st === inc.status ? "selected" : ""}>${statusLabel(st)}</option>`).join("")}</select>
                  <button data-inc-save="${inc.id}">Lưu xử lý</button>
                </div>
              </div>`
            : `<div><b>Phụ trách:</b> ${escapeHtml(inc.assigneeName || "Chưa giao")}</div><div>${escapeHtml(inc.resolution || "Đang chờ xử lý")}</div>`;
          return `<tr>
            <td>#${inc.id}</td>
            <td>${pill(inc.eventType)}<div class="hint">${fmtDateTime(inc.recordedAt)}</div></td>
            <td>${escapeHtml(inc.reporterName)}</td>
            <td>${escapeHtml(inc.content)}</td>
            <td>${actionHtml}</td>
            <td>${pill(inc.status)}</td>
          </tr>`;
        }))}
      </div>
      <div class="card"><h3>Lịch sử xử lý hồ sơ #${selectedId}</h3>
        ${table(["Thời gian", "Bước", "Hành động", "Chuyển trạng thái", "Người thực hiện", "Lý do / Ghi chú"], history.map(h =>
            `<tr><td>${fmtDateTime(h.timestamp)}</td><td>${escapeHtml(h.step)}</td><td>${escapeHtml(actionLabel(h.action))}</td><td>${escapeHtml(statusLabel(h.oldStatus))} → ${escapeHtml(statusLabel(h.newStatus))}</td><td>${escapeHtml(h.actorName)}</td><td>${escapeHtml(h.reason || "")}</td></tr>`
        ))}
      </div>` : "");

  root.querySelectorAll("[data-select-dossier]").forEach(btn => btn.addEventListener("click", async () => {
    state.dossierId = Number(btn.dataset.selectDossier);
    await renderTd02(root);
  }));
  $("#td-incident-form")?.addEventListener("submit", async e => {
    e.preventDefault();
    const form = Object.fromEntries(new FormData(e.currentTarget));
    try {
      await api(`/api/tracking/dossiers/${selectedId}/incidents`, {
        method: "POST",
        body: { eventType: form.eventType, content: form.content, assigneeAccountId: form.assigneeAccountId ? Number(form.assigneeAccountId) : null, resolution: form.resolution || "" }
      });
      notify("Đã ghi nhận sự cố / giám sát.");
      await renderTd02(root);
    } catch (err) { notify(err.message, true); }
  });
  root.querySelectorAll("[data-inc-save]").forEach(btn => btn.addEventListener("click", async () => {
    const id = Number(btn.dataset.incSave);
    const assigneeVal = root.querySelector(`[data-inc-assignee="${id}"]`).value;
    try {
      await api(`/api/tracking/incidents/${id}`, {
        method: "PUT",
        body: { assigneeAccountId: assigneeVal ? Number(assigneeVal) : null, resolution: root.querySelector(`[data-inc-res="${id}"]`).value, status: root.querySelector(`[data-inc-status="${id}"]`).value }
      });
      notify("Đã cập nhật xử lý sự cố.");
      await renderTd02(root);
    } catch (err) { notify(err.message, true); }
  }));
}

// ==================== TD-03: HAI PHIẾU ĐÁNH GIÁ & CÔNG NHẬN KẾT QUẢ ====================

async function renderTd03(root) {
  const report = await api("/api/tracking/progress");
  const items = report.items || [];
  const selectedId = pickDossierId(items);
  const role = state.auth.role;

  const canConfigCriteria = ["TRUONG_KHOA", "PHO_KHOA", "GIAO_VU", "NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI"].includes(role);
  const canEvaluate = ["NGUOI_HUONG_DAN", "NGUOI_QUAN_LY_THUC_TAP", "DON_VI_THUC_TAP", "GIANG_VIEN_HUONG_DAN", "QUAN_TRI"].includes(role);
  const canUnitConfirm = ["DON_VI_THUC_TAP", "NGUOI_QUAN_LY_THUC_TAP", "QUAN_TRI"].includes(role);
  const canFacultyReview = ["PHO_KHOA", "TRUONG_KHOA", "GIAO_VU", "QUAN_TRI"].includes(role);
  const canFacultyApprove = ["TRUONG_KHOA", "QUAN_TRI"].includes(role);
  const canAcademicRecord = ["NHAN_VIEN_DAO_TAO", "PHO_PHONG_DAO_TAO", "QUAN_TRI"].includes(role);

  if (!selectedId) {
    root.innerHTML = intro("TD-03 · Đánh giá & Công nhận kết quả", "Chưa có hồ sơ thực tập trong phạm vi của bạn.")
      + '<div class="card empty">Chưa có hồ sơ để đánh giá.</div>';
    return;
  }

  const bundle = await api(`/api/tracking/dossiers/${selectedId}/evaluations`);
  const criteria = bundle.criteria || [];
  const commentSheets = bundle.commentSheets || [];
  const scoreSheets = bundle.scoreSheets || [];
  const result = bundle.result;

  const latestComment = commentSheets[0];
  const latestScore = scoreSheets[0];
  const scoreByCrit = {};
  (latestScore?.scores || []).forEach(s => { scoreByCrit[s.criterionId] = s; });

  const hasSubmittedComment = commentSheets.some(s => s.status === "DA_NOP" || s.status === "DA_XAC_NHAN");
  const hasSubmittedScore = scoreSheets.some(s => s.status === "DA_NOP" || s.status === "DA_XAC_NHAN");

  root.innerHTML = intro("TD-03 · Hai phiếu đánh giá riêng & Công nhận kết quả 3 nấc",
      "Tách biệt Phiếu nhận xét và Phiếu chấm điểm theo tiêu chí đúng đợt; xác nhận theo đúng trình tự Đơn vị → Khoa → Phòng Đào tạo.")
    + dossierSelectorHtml(items, selectedId)
    + `<div class="card">
        <h3>Bộ tiêu chí chấm điểm — Đợt #${bundle.roundId} (Tổng trọng số: ${escapeHtml(bundle.totalWeight)}%)</h3>
        ${table(["Thứ tự", "Tên tiêu chí", "Điểm tối đa", "Trọng số (%)"], criteria.map(c =>
          `<tr><td>${c.order}</td><td>${escapeHtml(c.name)}</td><td>${escapeHtml(c.maxScore)}</td><td>${escapeHtml(c.weight)}%</td></tr>`
        ))}
        ${canConfigCriteria ? `<details class="mt-sm"><summary><b>Cấu hình lại bộ tiêu chí cho đợt #${bundle.roundId}</b></summary>
          <form id="td-criteria-form" class="mt-sm">
            <div id="td-criteria-rows" class="stack-sm">
              ${(criteria.length ? criteria : [
                { name: "Thái độ & chuyên cần", maxScore: 10, weight: 20, order: 1 },
                { name: "Kỹ năng chuyên môn", maxScore: 10, weight: 30, order: 2 },
                { name: "Chất lượng công việc", maxScore: 10, weight: 30, order: 3 },
                { name: "Báo cáo thực tập", maxScore: 10, weight: 20, order: 4 }
              ]).map((c, idx) => criteriaRowHtml(c.name, c.maxScore, c.weight, idx + 1)).join("")}
            </div>
            <div class="form-actions">
              <button type="button" id="td-add-criterion" class="secondary">+ Thêm tiêu chí</button>
              <button type="submit">Lưu bộ tiêu chí (tổng = 100%)</button>
            </div>
          </form>
        </details>` : ""}
      </div>`
    + `<div class="two-col">
        <div class="card">
          <h3>1. Phiếu nhận xét (Độc lập — không gắn dòng điểm)</h3>
          ${canEvaluate ? `<form id="td-comment-form" class="stack">
            <label>Nội dung nhận xét<textarea name="generalComment" required>${escapeHtml(latestComment?.generalComment || "")}</textarea></label>
            <div class="form-actions">
              <button type="submit" data-submit-flag="false" class="secondary">Lưu nháp</button>
              <button type="submit" data-submit-flag="true">Nộp phiếu nhận xét</button>
            </div>
          </form>` : ""}
          <div class="mt-sm">
            ${table(["Mã", "Người lập", "Trạng thái", "Nội dung"], commentSheets.map(s =>
              `<tr><td>#${s.id}</td><td>${escapeHtml(s.evaluatorName)}<div class="hint">${fmtDateTime(s.submittedAt)}</div></td><td>${pill(s.status)}</td><td>${escapeHtml(s.generalComment)}</td></tr>`
            ))}
          </div>
        </div>
        <div class="card">
          <h3>2. Phiếu chấm điểm theo tiêu chí</h3>
          ${canEvaluate ? `<form id="td-score-form" class="stack">
            <div class="table-wrap"><table>
              <thead><tr><th>Tiêu chí</th><th>Tối đa</th><th>Trọng số</th><th>Điểm</th><th>Nhận xét</th></tr></thead>
              <tbody>${criteria.map(c => {
                const old = scoreByCrit[c.id];
                return `<tr>
                  <td>${escapeHtml(c.name)}</td><td>${escapeHtml(c.maxScore)}</td><td>${escapeHtml(c.weight)}%</td>
                  <td><input type="number" step="0.25" min="0" max="${escapeHtml(c.maxScore)}" data-score-crit="${c.id}" value="${old ? escapeHtml(old.score) : ""}"></td>
                  <td><input data-score-cmt="${c.id}" value="${old ? escapeHtml(old.comment) : ""}"></td>
                </tr>`;
              }).join("")}</tbody>
            </table></div>
            <label>Nhận xét chung phiếu điểm<textarea name="generalComment">${escapeHtml(latestScore?.generalComment || "")}</textarea></label>
            <div class="form-actions">
              <button type="submit" data-submit-flag="false" class="secondary">Lưu nháp</button>
              <button type="submit" data-submit-flag="true">Nộp phiếu chấm điểm</button>
            </div>
          </form>` : ""}
          <div class="mt-sm">
            ${table(["Mã", "Người chấm", "Điểm quy đổi", "Trạng thái", "Chi tiết"], scoreSheets.map(s =>
              `<tr><td>#${s.id}</td><td>${escapeHtml(s.evaluatorName)}<div class="hint">${fmtDateTime(s.submittedAt)}</div></td><td><b>${escapeHtml(s.computedScore ?? "—")}</b></td><td>${pill(s.status)}</td><td>${(s.scores || []).map(l => `<div>${escapeHtml(l.criterionName)}: <b>${escapeHtml(l.score)}/${escapeHtml(l.maxScore)}</b> (${escapeHtml(l.weight)}%)</div>`).join("")}</td></tr>`
            ))}
          </div>
        </div>
      </div>`
    + `<div class="card">
        <h3>3. Xác nhận hoàn thành &amp; Công nhận kết quả (3 nấc)</h3>
        <div class="meta-row">
          <span><b>Phiếu nhận xét:</b> ${hasSubmittedComment ? '<span class="pill good">ĐÃ NỘP</span>' : '<span class="pill bad">CHƯA ĐỦ</span>'}</span>
          <span><b>Phiếu chấm điểm:</b> ${hasSubmittedScore ? '<span class="pill good">ĐÃ NỘP</span>' : '<span class="pill bad">CHƯA ĐỦ</span>'}</span>
          <span><b>Điểm tổng kết:</b> <b>${result ? escapeHtml(result.finalScore) : "—"}</b></span>
          <span><b>Kết luận:</b> ${result ? pill(result.conclusion) : "—"}</span>
          <span><b>Trạng thái:</b> ${result ? pill(result.status) : '<span class="pill wait">Chưa xác nhận</span>'}</span>
        </div>
        <div class="mt-sm">
          ${table(["Mốc xử lý", "Người thực hiện", "Thời điểm", "Trạng thái"], [
            `<tr><td>1. Đơn vị thực tập xác nhận hoàn thành</td><td>${escapeHtml(result?.unitConfirmedByName || "Chưa xác nhận")}</td><td>${fmtDateTime(result?.unitConfirmedAt)}</td><td>${result?.unitConfirmedById ? '<span class="pill good">HOÀN TẤT</span>' : '<span class="pill wait">CHỜ</span>'}</td></tr>`,
            `<tr><td>2. Khoa thẩm định &amp; phê duyệt</td><td>${escapeHtml(result?.facultyApprovedByName || "Chưa phê duyệt")}</td><td>${fmtDateTime(result?.facultyApprovedAt)}</td><td>${result?.facultyApprovedById ? '<span class="pill good">ĐÃ DUYỆT</span>' : (result?.status === "TRA_LAI" ? '<span class="pill bad">TRẢ LẠI</span>' : '<span class="pill wait">CHỜ</span>')}</td></tr>`,
            `<tr><td>3. Phòng Đào tạo ghi nhận học vụ</td><td>${escapeHtml(result?.academicRecordedByName || "Chưa ghi nhận")}</td><td>${fmtDateTime(result?.academicRecordedAt)}</td><td>${result?.academicRecordedById ? '<span class="pill good">ĐÃ GHI NHẬN</span>' : '<span class="pill wait">CHỜ</span>'}</td></tr>`
          ])}
        </div>
        <div class="form-actions">
          ${canUnitConfirm ? '<button id="td-unit-confirm">1. Đơn vị xác nhận hoàn thành</button>' : ""}
          ${canFacultyReview ? '<button id="td-faculty-review" class="secondary">Ghi ý kiến rà soát chuyên môn</button>' : ""}
          ${canFacultyApprove ? '<button id="td-faculty-approve">2. Trưởng khoa phê duyệt kết quả</button><button id="td-faculty-return" class="danger">Trả lại đơn vị</button>' : ""}
          ${canAcademicRecord ? '<button id="td-academic-record">3. Phòng Đào tạo ghi nhận học vụ</button>' : ""}
        </div>
      </div>`;

  $("#td-dossier-select")?.addEventListener("change", async e => { state.dossierId = Number(e.target.value); await renderTd03(root); });
  $("#td-add-criterion")?.addEventListener("click", () => {
    const container = $("#td-criteria-rows");
    container.insertAdjacentHTML("beforeend", criteriaRowHtml("", 10, 0, container.children.length + 1));
  });
  $("#td-criteria-form")?.addEventListener("submit", async e => {
    e.preventDefault();
    const rows = Array.from(root.querySelectorAll(".crit-row")).map((row, idx) => ({
      name: row.querySelector("[data-c-name]").value.trim(),
      maxScore: Number(row.querySelector("[data-c-max]").value),
      weight: Number(row.querySelector("[data-c-weight]").value),
      order: idx + 1
    }));
    try {
      await api(`/api/tracking/rounds/${bundle.roundId}/criteria`, { method: "POST", body: { criteria: rows } });
      notify("Đã lưu bộ tiêu chí chấm điểm.");
      await renderTd03(root);
    } catch (err) { notify(err.message, true); }
  });
  $("#td-comment-form")?.addEventListener("submit", async e => {
    e.preventDefault();
    const submit = e.submitter?.dataset.submitFlag === "true";
    try {
      await api(`/api/tracking/dossiers/${selectedId}/evaluations/comment`, {
        method: "POST",
        body: { generalComment: e.currentTarget.querySelector("[name=generalComment]").value, submit }
      });
      notify(submit ? "Đã nộp phiếu nhận xét." : "Đã lưu nháp phiếu nhận xét.");
      await renderTd03(root);
    } catch (err) { notify(err.message, true); }
  });
  $("#td-score-form")?.addEventListener("submit", async e => {
    e.preventDefault();
    const submit = e.submitter?.dataset.submitFlag === "true";
    const scores = [];
    for (const c of criteria) {
      const raw = root.querySelector(`[data-score-crit="${c.id}"]`).value;
      if (raw !== "") scores.push({ criterionId: c.id, score: Number(raw), comment: root.querySelector(`[data-score-cmt="${c.id}"]`).value });
    }
    try {
      await api(`/api/tracking/dossiers/${selectedId}/evaluations/score`, {
        method: "POST",
        body: { generalComment: e.currentTarget.querySelector("[name=generalComment]").value, submit, scores }
      });
      notify(submit ? "Đã nộp phiếu chấm điểm." : "Đã lưu nháp phiếu chấm điểm.");
      await renderTd03(root);
    } catch (err) { notify(err.message, true); }
  });
  $("#td-unit-confirm")?.addEventListener("click", async () => {
    const note = await requestText("Xác nhận hoàn thành", "Bạn có thể ghi thêm ghi chú gửi Phòng Đào tạo.", "Ghi chú xác nhận", true);
    if (note === null) return;
    try {
      await api(`/api/tracking/dossiers/${selectedId}/result/unit-confirm`, { method: "POST", body: { note } });
      notify("Đơn vị đã xác nhận hoàn thành thực tập.");
      await renderTd03(root);
    } catch (err) { notify(err.message, true); }
  });
  $("#td-faculty-review")?.addEventListener("click", async () => {
    const comment = await requestText("Rà soát chuyên môn", "Nhập ý kiến của Khoa để lưu vào hồ sơ.", "Ý kiến rà soát");
    if (!comment) return;
    try {
      await api(`/api/tracking/dossiers/${selectedId}/result/faculty-review`, { method: "POST", body: { comment } });
      notify("Đã lưu ý kiến rà soát chuyên môn.");
    } catch (err) { notify(err.message, true); }
  });
  $("#td-faculty-approve")?.addEventListener("click", async () => {
    try {
      await api(`/api/tracking/dossiers/${selectedId}/result/faculty-approve`, { method: "POST", body: { approve: true, reason: "" } });
      notify("Trưởng khoa đã phê duyệt kết quả.");
      await renderTd03(root);
    } catch (err) { notify(err.message, true); }
  });
  $("#td-faculty-return")?.addEventListener("click", async () => {
    const reason = await requestText("Trả lại kết quả", "Ghi rõ nội dung cần đơn vị hoàn thiện.", "Lý do trả lại");
    if (!reason) return;
    try {
      await api(`/api/tracking/dossiers/${selectedId}/result/faculty-approve`, { method: "POST", body: { approve: false, reason } });
      notify("Đã trả lại kết quả để đơn vị hoàn thiện.");
      await renderTd03(root);
    } catch (err) { notify(err.message, true); }
  });
  $("#td-academic-record")?.addEventListener("click", async () => {
    const note = await requestText("Ghi nhận kết quả học vụ", "Bạn có thể ghi chú thêm vào lịch sử xử lý.", "Ghi chú", true);
    if (note === null) return;
    try {
      await api(`/api/tracking/dossiers/${selectedId}/result/academic-record`, { method: "POST", body: { note } });
      notify("Phòng Đào tạo đã ghi nhận kết quả học vụ chính thức.");
      await renderTd03(root);
    } catch (err) { notify(err.message, true); }
  });
}

function criteriaRowHtml(name, maxScore, weight, order) {
  return `<div class="crit-row form-grid">
    <label>Tiêu chí #${order}<input data-c-name required maxlength="200" value="${escapeHtml(name)}"></label>
    <label>Điểm tối đa<input data-c-max type="number" step="0.5" min="1" max="100" required value="${escapeHtml(maxScore)}"></label>
    <label>Trọng số (%)<input data-c-weight type="number" step="1" min="0" max="100" required value="${escapeHtml(weight)}"></label>
  </div>`;
}

document.querySelectorAll("#menu button").forEach(btn => btn.addEventListener("click", () => openTab(btn.dataset.tab)));
$("#toggle-password").addEventListener("click", () => {
  const input = $("#password");
  const show = input.type === "password";
  input.type = show ? "text" : "password";
  $("#toggle-password").textContent = show ? "Ẩn" : "Hiện";
});
$("#login-form").addEventListener("submit", async event => {
  event.preventDefault();
  const btn = event.currentTarget.querySelector("button[type=submit]");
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
