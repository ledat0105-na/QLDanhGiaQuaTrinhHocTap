const $ = (selector) => document.querySelector(selector);
const state = { auth: null, activeMenu: "", toastTimer: null };

const titles = {
  results: "Điểm và nhận xét", registration: "Đăng ký thực tập", "my-dossiers": "Hồ sơ của tôi", assigned: "Hồ sơ được phân công",
  review: "Duyệt hồ sơ", "missing-unit": "Hồ sơ thiếu đơn vị", rounds: "Kế hoạch và đợt",
  eligibility: "Xét điều kiện", intake: "Tiếp nhận và phân công", monitoring: "Theo dõi hồ sơ", dossiers: "Hồ sơ",
  "course-grades": "Nhập điểm học phần", "grade-review": "Duyệt và công bố điểm", "grade-stats": "Thống kê điểm",
  "academic-units": "Đơn vị học vụ", "internship-units": "Đơn vị thực tập", accounts: "Tài khoản và vai trò", students: "Hồ sơ sinh viên"
};

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;"}[c]));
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

function showDialog({title, message = "", bodyHtml = "", inputLabel = "", inputPlaceholder = "",
  inputRequired = false, confirmLabel = "Xác nhận", cancelLabel = "Hủy", closeOnly = false, danger = false}) {
  return new Promise(resolve => {
    const host = $("#dialog-host");
    const field = inputLabel ? `<label class="dialog-field">${escapeHtml(inputLabel)}
      <textarea data-dialog-input rows="4" maxlength="4000" placeholder="${escapeHtml(inputPlaceholder)}"></textarea>
      <span class="dialog-validation hidden">Vui lòng nhập nội dung trước khi tiếp tục.</span></label>` : "";
    host.innerHTML = `<div class="dialog-backdrop"><section class="dialog-card" role="dialog" aria-modal="true" aria-labelledby="dialog-title">
      <header class="dialog-header"><div><span class="eyebrow">XÁC NHẬN THAO TÁC</span><h2 id="dialog-title">${escapeHtml(title)}</h2></div>
      <button type="button" class="icon-button" data-dialog-cancel aria-label="Đóng">×</button></header>
      <div class="dialog-body">${message ? `<p class="dialog-copy">${escapeHtml(message)}</p>` : ""}${field}${bodyHtml}</div>
      <footer class="dialog-actions">${closeOnly ? "" : `<button type="button" class="secondary" data-dialog-cancel>${escapeHtml(cancelLabel)}</button>`}
        <button type="button" class="${danger ? "danger" : ""}" data-dialog-confirm>${escapeHtml(closeOnly ? "Đóng" : confirmLabel)}</button></footer>
    </section></div>`;
    const backdrop = host.querySelector(".dialog-backdrop");
    const input = host.querySelector("[data-dialog-input]");
    let finished = false;
    const finish = confirmed => {
      if (finished) return;
      finished = true;
      document.removeEventListener("keydown", onKeyDown);
      host.innerHTML = "";
      resolve({confirmed, value: input?.value.trim() ?? ""});
    };
    const onKeyDown = event => { if (event.key === "Escape" && !closeOnly) finish(false); };
    document.addEventListener("keydown", onKeyDown);
    host.querySelectorAll("[data-dialog-cancel]").forEach(button => button.addEventListener("click", () => finish(false)));
    host.querySelector("[data-dialog-confirm]").addEventListener("click", () => {
      if (inputRequired && !input?.value.trim()) {
        host.querySelector(".dialog-validation")?.classList.remove("hidden");
        input?.focus();
        return;
      }
      finish(true);
    });
    backdrop.addEventListener("click", event => { if (event.target === backdrop && !closeOnly) finish(false); });
    (input || host.querySelector("[data-dialog-confirm]")).focus();
  });
}

async function confirmDialog(title, message, danger = false) {
  return (await showDialog({title, message, confirmLabel: "Tiếp tục", danger})).confirmed;
}

async function requestText(title, message, inputLabel = "Lý do", required = true) {
  const result = await showDialog({title, message, inputLabel, inputRequired: required,
    inputPlaceholder: "Nhập nội dung…", confirmLabel: "Gửi yêu cầu"});
  return result.confirmed ? result.value : null;
}

async function showInformation(title, bodyHtml) {
  await showDialog({title, bodyHtml, closeOnly: true});
}

async function api(path, options = {}) {
  const headers = { ...(options.headers || {}) };
  if (state.auth?.token) headers.Authorization = `Bearer ${state.auth.token}`;
  if (options.body !== undefined) headers["Content-Type"] = "application/json";
  const response = await fetch(path, { ...options, headers, body: options.body === undefined ? undefined : JSON.stringify(options.body) });
  if (response.status === 401 && path !== "/api/auth/login") signOut(false);
  const text = await response.text();
  let data = null;
  if (text) { try { data = JSON.parse(text); } catch { data = text; } }
  if (!response.ok) throw new Error(data?.message || data?.detail || `Yêu cầu lỗi (${response.status}).`);
  return data;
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
  const menu = $("#menu");
  menu.innerHTML = "";
  for (const item of auth.menu || []) {
    const button = document.createElement("button");
    button.textContent = item.label;
    button.dataset.menu = item.id;
    button.addEventListener("click", () => openMenu(item.id));
    menu.append(button);
  }
  const first = auth.menu?.[0]?.id || "dossiers";
  openMenu(state.activeMenu && (auth.menu || []).some(item => item.id === state.activeMenu) ? state.activeMenu : first);
}

function roleLabel(role) {
  return ({SINH_VIEN:"Sinh viên",GIANG_VIEN_HUONG_DAN:"Giảng viên hướng dẫn",NGUOI_HUONG_DAN:"Giảng viên hướng dẫn",
    NHAN_VIEN_DAO_TAO:"Phòng Đào tạo",GIAO_VU:"Phòng Đào tạo",PHO_PHONG_DAO_TAO:"Phòng Đào tạo",
    NHAN_VIEN_CTSV:"Phòng CTSV",PHO_PHONG_CTSV:"Phòng CTSV",TRUONG_KHOA:"Trưởng khoa",QUAN_TRI:"Quản trị viên"})[role] || role;
}

async function signOut(callServer = true) {
  if (callServer && state.auth?.token) { try { await api("/api/auth/logout", {method:"POST"}); } catch {} }
  state.auth = null;
  state.activeMenu = "";
  sessionStorage.removeItem("internship-token");
  showLogin();
}

async function openMenu(id) {
  state.activeMenu = id;
  $("#page-title").textContent = titles[id] || "Tổng quan";
  document.querySelectorAll("#menu button").forEach(button => button.classList.toggle("active", button.dataset.menu === id));
  const content = $("#content");
  content.innerHTML = '<div class="empty">Đang tải…</div>';
  try {
    if (id === "rounds") await renderRounds(content);
    else if (id === "eligibility") await renderEligibility(content);
    else if (id === "results") await renderResults(content);
    else if (id === "registration") await renderRegistration(content);
    else if (id === "course-grades") await renderCourseGrades(content);
    else if (id === "grade-review") await renderGradeReview(content);
    else if (id === "grade-stats") await renderGradeStats(content);
    else if (id === "academic-units") await renderAcademicUnits(content);
    else if (id === "internship-units") await renderInternshipUnits(content);
    else if (id === "accounts") await renderManagedAccounts(content);
    else if (id === "students") await renderStudentProfiles(content);
    else await renderDossiers(content, id);
  } catch (error) { content.innerHTML = `<div class="card empty">${escapeHtml(error.message)}</div>`; }
}

function intro(title, description) {
  return `<div class="page-intro"><h2>${escapeHtml(title)}</h2><p>${escapeHtml(description)}</p></div>`;
}

function statusPill(status) {
  const style = ["DAT","DA_PHE_DUYET","DA_TIEP_NHAN","DANG_THUC_TAP","DA_DUYET","DA_CONG_BO","DA_DUYET_DIEU_CHINH"].includes(status) ? "good"
    : ["TU_CHOI","KHONG_DAT","HUY","TRA_LAI","TRA_LAI_DIEU_CHINH"].includes(status) ? "bad" : "wait";
  const label = ({NHAP:"Nháp",CHO_PHE_DUYET:"Chờ Trưởng khoa duyệt",DA_PHE_DUYET:"Đã duyệt",
    MO_DANG_KY:"Đang mở đăng ký",DONG_DANG_KY:"Đã đóng đăng ký",KET_THUC:"Đã kết thúc",
    TU_CHOI:"Từ chối",HUY:"Đã hủy",DAT:"Đạt",KHONG_DAT:"Không đạt",
    CHO_GOI_DON_VI:"Chờ hỗ trợ đơn vị",CHO_DUYET:"Chờ duyệt hồ sơ",
    CHO_TIEP_NHAN:"Chờ tiếp nhận",DA_TIEP_NHAN:"Đã tiếp nhận",DANG_THUC_TAP:"Đang thực tập",
    VANG_CO_PHEP:"Vắng có lý do",DA_DUYET:"Đã duyệt",DA_CONG_BO:"Đã công bố",
    TRA_LAI:"Cần chỉnh sửa",DIEU_CHINH_NHAP:"Đang soạn điều chỉnh",TRA_LAI_DIEU_CHINH:"Điều chỉnh cần sửa",
    CHO_DUYET_DIEU_CHINH:"Chờ duyệt điều chỉnh",DA_DUYET_DIEU_CHINH:"Điều chỉnh đã duyệt"})[status] || status;
  return `<span class="pill ${style}">${escapeHtml(label)}</span>`;
}

function table(headers, rows) {
  if (!rows.length) return '<div class="empty">Chưa có dữ liệu.</div>';
  return `<div class="table-wrap"><table><thead><tr>${headers.map(h=>`<th>${escapeHtml(h)}</th>`).join("")}</tr></thead><tbody>${rows.join("")}</tbody></table></div>`;
}

async function renderResults(root) {
  const results = await api("/api/me/ket-qua");
  root.innerHTML = intro("Điểm và nhận xét", "Chỉ xem được kết quả của chính bạn sau khi Phòng Đào tạo công bố.");
  if (!results.length) {
    root.innerHTML += '<div class="card empty">Chưa có kết quả được công bố.</div>';
    return;
  }
  const rows = results.map(item => {
    const componentScores = item.components?.length
      ? item.components.map(c => `<span class="component-score"><b>${escapeHtml(c.name)}</b><span>${c.score == null ? "—" : Number(c.score).toFixed(2)} / ${Number(c.maximum).toFixed(2)}</span></span>`).join("")
      : '<span class="hint">Không có điểm thành phần.</span>';
    const absent = item.attendanceStatus === "VANG_CO_PHEP";
    const conclusion = item.conclusion === "DAT" ? "Đạt" : item.conclusion === "CHUA_DAT" ? "Chưa đạt" : "Đã công bố";
    const note = absent
      ? [`Lý do vắng: ${item.absenceReason || "Chưa ghi"}`, item.comments].filter(Boolean).join(" · ")
      : item.comments || "Chưa có nhận xét.";
    return `<tr><td>${escapeHtml(item.semester)}</td><td>${escapeHtml(item.schoolYear)}</td>
      <td><strong>${escapeHtml(item.roundName)}</strong>${item.classCode ? `<small class="sub-cell">${escapeHtml(item.classCode)}</small>` : ""}</td>
      <td><div class="component-scores">${componentScores}</div></td>
      <td class="score-total">${absent ? "—" : item.score == null ? "Chưa có" : Number(item.score).toFixed(2)}</td>
      <td>${absent ? statusPill("VANG_CO_PHEP") : escapeHtml(conclusion)}</td>
      <td>${escapeHtml(note).replace(/\n/g, "<br>")}</td>
      <td>${escapeHtml(item.publishedAt || "—")}</td></tr>`;
  });
  root.innerHTML += `<div class="card">${table(["Học kỳ","Năm học","Học phần / đợt","Điểm thành phần","Điểm tổng","Trạng thái","Nhận xét","Ngày công bố"], rows)}</div>`;
}

async function renderRounds(root) {
  const canCreate = ["NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","QUAN_TRI"].includes(state.auth.role);
  const [rounds, departments] = await Promise.all([api("/api/rounds"), canCreate ? api("/api/departments") : Promise.resolve([])]);
  root.innerHTML = intro("Kế hoạch và đợt thực tập", "Tạo đợt ở trạng thái nháp, gửi Trưởng khoa duyệt rồi mới mở đăng ký.")
    + (canCreate ? `<form id="round-form" class="card"><h3>Tạo kế hoạch / đợt</h3><div class="form-grid">
      <label>Khoa<select name="departmentId" required>${departments.map(d=>`<option value="${d.id}">${escapeHtml(d.name)}</option>`).join("")}</select></label>
      <label>Tên đợt<input name="name" maxlength="200" required placeholder="Thực tập học kỳ 1"></label>
      <label>Học kỳ<input name="semester" maxlength="30" required value="Học kỳ 1"></label>
      <label>Năm học<input name="schoolYear" maxlength="20" required placeholder="2026-2027"></label>
      <label>Ngày bắt đầu<input name="startDate" type="date" required></label><label>Ngày kết thúc<input name="endDate" type="date" required></label>
      <label>Mở đăng ký lúc<input name="opensAt" type="datetime-local" required></label><label>Đóng đăng ký lúc<input name="closesAt" type="datetime-local" required></label>
      <label>Lịch báo cáo<input name="reportAt" type="datetime-local" required></label><label class="wide">Nội dung đề xuất<textarea name="proposal"></textarea></label>
      </div><div class="form-actions"><button>Tạo đợt nháp</button></div></form>` : "")
    + `<div class="card"><h3>Danh sách đợt</h3><div id="round-table"></div></div>`;
  $("#round-form")?.addEventListener("submit", async event => {
    event.preventDefault();
    const data = Object.fromEntries(new FormData(event.currentTarget));
    data.departmentId = Number(data.departmentId);
    try { await api("/api/rounds", {method:"POST", body:data}); notify("Đã tạo đợt nháp."); await renderRounds(root); }
    catch(error){ notify(error.message, true); }
  });
  const canManage = ["NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","QUAN_TRI","TRUONG_KHOA"].includes(state.auth.role);
  const rows = rounds.map(round => {
    const actions = [];
    if (canManage && round.status === "NHAP" && state.auth.role !== "TRUONG_KHOA") actions.push(`<button data-status="CHO_PHE_DUYET" data-id="${round.id}">Gửi duyệt</button>`);
    if (canManage && round.status === "CHO_PHE_DUYET" && ["TRUONG_KHOA","QUAN_TRI"].includes(state.auth.role)) {
      actions.push(`<button data-status="DA_PHE_DUYET" data-id="${round.id}">Duyệt đợt</button>`);
      actions.push(`<button class="danger" data-status="TU_CHOI" data-id="${round.id}">Từ chối</button>`);
    }
    if (canManage && round.status === "DA_PHE_DUYET" && state.auth.role !== "TRUONG_KHOA") actions.push(`<button data-status="MO_DANG_KY" data-id="${round.id}">Mở đăng ký</button>`);
    if (canManage && round.status === "MO_DANG_KY" && state.auth.role !== "TRUONG_KHOA") actions.push(`<button data-status="DONG_DANG_KY" data-id="${round.id}">Đóng đăng ký</button>`);
    return `<tr><td>${round.id}</td><td>${escapeHtml(round.name)}</td><td>${escapeHtml(round.semester)} · ${escapeHtml(round.schoolYear)}</td><td>${escapeHtml(round.opensAt)} – ${escapeHtml(round.closesAt)}</td><td>${statusPill(round.status)}</td><td><div class="row-actions">${actions.join("")}</div></td></tr>`;
  });
  $("#round-table").innerHTML = table(["Mã","Đợt","Học kỳ","Thời gian đăng ký","Trạng thái","Thao tác"], rows);
  root.querySelectorAll("[data-status]").forEach(button => button.addEventListener("click", async () => {
    if (button.dataset.status === "TU_CHOI" && !await confirmDialog("Từ chối đợt thực tập", "Đợt này sẽ chuyển sang trạng thái từ chối.", true)) return;
    try { await api(`/api/rounds/${button.dataset.id}/status`, {method:"PUT",body:{status:button.dataset.status}}); notify(button.dataset.status === "TU_CHOI" ? "Đã từ chối đợt." : "Đã cập nhật trạng thái đợt."); await renderRounds(root); }
    catch(error){ notify(error.message,true); }
  }));
}

async function renderEligibility(root) {
  const rounds = await api("/api/rounds");
  root.innerHTML = intro("Xét điều kiện trước đăng ký", "Ghi kết luận đạt / không đạt và minh chứng cho từng tiêu chí.")
    + `<form id="eligibility-form" class="card"><h3>Kết quả xét</h3><div class="form-grid">
      <label>Đợt<select name="roundId" required>${rounds.length ? rounds.map(r=>`<option value="${r.id}">${escapeHtml(r.name)} · ${escapeHtml(r.status)}</option>`).join("") : '<option value="">Chưa có đợt</option>'}</select></label>
      <label>Sinh viên<select name="studentId" id="eligibility-student" required><option value="">Chọn đợt trước</option></select></label>
      <div class="wide">
        <div class="criterion-tools"><div><strong>Tiêu chí và minh chứng</strong><p class="hint">Kết luận tự động đạt khi tất cả tiêu chí đều đạt.</p></div><button type="button" id="add-criterion" class="secondary">Thêm tiêu chí</button></div>
        <div id="criteria-list" class="criteria-list"></div>
        <p id="eligibility-summary" class="hint" aria-live="polite"></p>
      </div>
      <label class="wide">Lý do kết luận<textarea name="reason" required></textarea></label>
      </div><div class="form-actions"><button type="submit" ${rounds.length ? "" : "disabled"}>Lưu kết quả xét</button></div></form>
      <div class="card"><h3>Kết quả đã ghi nhận</h3><div id="eligibility-table"></div></div>`;

  const criteriaList = root.querySelector("#criteria-list");
  const addCriterion = () => {
    if (criteriaList.children.length >= 25) { notify("Mỗi lần xét tối đa 25 tiêu chí.", true); return; }
    criteriaList.insertAdjacentHTML("beforeend", `<div class="criterion-item">
      <div class="criterion-header"><strong>Tiêu chí ${criteriaList.children.length + 1}</strong><button type="button" class="secondary" data-remove-criterion>Gỡ</button></div>
      <div class="criterion-grid">
        <label>Tên tiêu chí<input name="name" maxlength="200" required placeholder="Ví dụ: Học phần tiên quyết"></label>
        <label>Ngưỡng áp dụng<input name="threshold" maxlength="150" required placeholder="Ví dụ: Đạt từ 5 điểm"></label>
        <label>Giá trị đối chiếu<input name="comparedValue" maxlength="150" required placeholder="Ví dụ: 7.5 điểm"></label>
        <label>Kết quả<select name="passed" required><option value="">Chọn kết quả</option><option value="true">Đạt</option><option value="false">Không đạt</option></select></label>
        <label class="wide">Đường dẫn / ghi chú minh chứng<textarea name="evidence" maxlength="20000" required placeholder="Nhập đường dẫn hoặc mô tả minh chứng"></textarea></label>
      </div></div>`);
    criteriaList.querySelectorAll("[data-remove-criterion]").forEach(button => button.onclick = () => {
      if (criteriaList.children.length <= 1) return;
      button.closest(".criterion-item").remove();
      criteriaList.querySelectorAll(".criterion-header strong").forEach((label, index) => label.textContent = `Tiêu chí ${index + 1}`);
      criteriaList.querySelectorAll("[data-remove-criterion]").forEach(remove => remove.disabled = criteriaList.children.length === 1);
      syncConclusion();
    });
    criteriaList.querySelectorAll("[data-remove-criterion]").forEach(button => button.disabled = criteriaList.children.length === 1);
    criteriaList.querySelectorAll('[name="passed"]').forEach(select => select.onchange = syncConclusion);
    syncConclusion();
  };
  const syncConclusion = () => {
    const outcomes = [...criteriaList.querySelectorAll('[name="passed"]')].map(select => select.value);
    const summary = root.querySelector("#eligibility-summary");
    if (outcomes.some(value => !value)) summary.textContent = "Chọn kết quả cho từng tiêu chí để xác định kết luận.";
    else summary.textContent = `Kết luận dự kiến: ${outcomes.every(value => value === "true") ? "ĐẠT" : "KHÔNG ĐẠT"}.`;
  };
  root.querySelector("#add-criterion").addEventListener("click", addCriterion);
  addCriterion();

  let loadSequence = 0;
  const load = async () => {
    const sequence = ++loadSequence;
    const round = rounds.find(item => item.id === Number(root.querySelector('[name="roundId"]').value));
    const studentSelect = root.querySelector("#eligibility-student");
    const submitButton = root.querySelector('#eligibility-form button[type="submit"]');
    if (!round) {
      studentSelect.innerHTML = '<option value="">Chưa có đợt để xét</option>';
      studentSelect.disabled = true;
      submitButton.disabled = true;
      root.querySelector("#eligibility-table").innerHTML = '<div class="empty">Chưa có đợt thực tập.</div>';
      return;
    }
    studentSelect.disabled = true;
    submitButton.disabled = true;
    try {
      const [students, result] = await Promise.all([
        api(`/api/students?departmentId=${round.departmentId}`),
        api(`/api/rounds/${round.id}/eligibility`)
      ]);
      if (sequence !== loadSequence) return;
      studentSelect.innerHTML = students.length
        ? students.map(s=>`<option value="${s.studentId}">${escapeHtml(s.studentCode)} · ${escapeHtml(s.fullName)}</option>`).join("")
        : '<option value="">Khoa chưa có sinh viên đang học</option>';
      studentSelect.disabled = students.length === 0;
      submitButton.disabled = students.length === 0;
      root.querySelector("#eligibility-table").innerHTML = table(["Mã SV","Sinh viên","Kết luận","Lý do","Tiêu chí và minh chứng"], result.map(item=>`<tr><td>${escapeHtml(item.studentCode)}</td><td>${escapeHtml(item.fullName)}</td><td>${statusPill(item.conclusion)}</td><td>${escapeHtml(item.reason)}</td><td>${item.criteria.map(c=>`<div><b>${escapeHtml(c.name)}</b>: ${escapeHtml(c.comparedValue)} / ${escapeHtml(c.threshold)} · ${escapeHtml(c.passed ? "Đạt" : "Không đạt")} · ${escapeHtml(c.evidence)}</div>`).join("")}</td></tr>`));
    } catch(error) {
      if (sequence === loadSequence) notify(error.message, true);
    }
  };
  root.querySelector('[name="roundId"]').addEventListener("change", load);
  root.querySelector("#eligibility-form").addEventListener("submit", async event=>{
    event.preventDefault();
    const form = Object.fromEntries(new FormData(event.currentTarget));
    const criteria = [...criteriaList.querySelectorAll(".criterion-item")].map(item => ({
      name: item.querySelector('[name="name"]').value.trim(),
      threshold: item.querySelector('[name="threshold"]').value.trim(),
      comparedValue: item.querySelector('[name="comparedValue"]').value.trim(),
      evidence: item.querySelector('[name="evidence"]').value.trim(),
      passed: item.querySelector('[name="passed"]').value === "true"
    }));
    const button = root.querySelector('#eligibility-form button[type="submit"]');
    button.disabled = true;
    try {
      await api(`/api/rounds/${form.roundId}/eligibility`, {method:"POST",body:{studentId:Number(form.studentId),eligible:criteria.every(item=>item.passed),reason:form.reason.trim(),criteria}});
      notify("Đã lưu kết quả xét cùng các tiêu chí và minh chứng.");
      await load();
    }
    catch(error){notify(error.message,true);}
    finally { button.disabled = false; }
  });
  await load();
}

async function renderRegistration(root) {
  const [rounds, organisations] = await Promise.all([api("/api/rounds"),api("/api/organisations")]);
  root.innerHTML = intro("Nộp hồ sơ thực tập", "Nếu chưa có đơn vị, gửi hồ sơ sang hàng đợi Trưởng khoa xử lý.")
    + `<form id="registration-form" class="card"><h3>Thông tin đăng ký</h3><div class="form-grid">
      <label>Đợt<select name="roundId" required ${rounds.length ? "" : "disabled"}>${rounds.length ? rounds.map(r=>`<option value="${r.id}">${escapeHtml(r.name)}</option>`).join("") : '<option value="">Không có đợt đang mở đủ điều kiện</option>'}</select></label>
      <label>Đơn vị thực tập<select name="organisationId"><option value="0">Chưa có đơn vị — cần Trưởng khoa hỗ trợ</option>${organisations.map(o=>`<option value="${o.id}">${escapeHtml(o.name)}</option>`).join("")}</select></label>
      <label>Vị trí dự kiến<input name="position" required maxlength="200"></label>
      <label class="wide">Mô tả công việc<textarea name="description" maxlength="4000"></textarea></label>
      </div><div class="form-actions"><button ${rounds.length?"":"disabled"}>Nộp hồ sơ</button></div>${rounds.length ? "" : '<p class="hint">Chỉ đợt đang mở và đã có kết luận đạt mới hiện ở đây.</p>'}</form>`;
  $("#registration-form").addEventListener("submit", async event=>{
    event.preventDefault(); const form=Object.fromEntries(new FormData(event.currentTarget));
    try { await api("/api/dossiers", {method:"POST",body:{roundId:Number(form.roundId),organisationId:Number(form.organisationId),position:form.position,description:form.description}}); notify("Đã nộp hồ sơ."); await openMenu("my-dossiers"); }
    catch(error){notify(error.message,true);}
  });
}

async function renderDossiers(root, menuId) {
  const canAssign = ["NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","TRUONG_KHOA","QUAN_TRI"].includes(state.auth.role);
  const canReceive = ["NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","QUAN_TRI"].includes(state.auth.role);
  let advisors=[], organisations=[];
  if (canAssign) [advisors,organisations]=await Promise.all([api("/api/advisors"),api("/api/organisations")]);
  const path = menuId === "monitoring" ? "/api/monitoring/intake" : "/api/dossiers";
  const dossiers = await api(path);
  const filterStatus = menuId === "missing-unit" ? "CHO_GOI_DON_VI" : menuId === "review" ? "CHO_DUYET" : null;
  const visible = filterStatus ? dossiers.filter(item=>item.status===filterStatus) : dossiers;
  const introText = menuId === "missing-unit" ? "Hồ sơ chưa có đơn vị được chuyển vào hàng đợi để Trưởng khoa / Phòng Đào tạo hỗ trợ."
    : menuId === "intake" ? "Theo dõi hồ sơ tiếp nhận, gán GVHD và bổ sung đơn vị còn thiếu."
    : menuId === "review" ? "Chọn hồ sơ đang chờ duyệt để ra quyết định."
    : "Xem trạng thái hồ sơ trong phạm vi quyền của tài khoản.";
  root.innerHTML = intro(titles[menuId] || "Hồ sơ", introText) + `<div class="card"><div id="dossier-table"></div></div>`;
  const rows = visible.map(item=>{
    const actions=[];
    if (canAssign) {
      actions.push(`<select data-advisor-for="${item.id}"><option value="">Chọn GVHD</option>${advisors.map(a=>`<option value="${a.accountId}" ${a.accountId===item.advisorAccountId?"selected":""}>${escapeHtml(a.fullName)}</option>`).join("")}</select><button data-assign-advisor="${item.id}">Gán GVHD</button>`);
      if (item.status === "CHO_GOI_DON_VI") actions.push(`<select data-org-for="${item.id}"><option value="">Chọn đơn vị</option>${organisations.map(o=>`<option value="${o.id}">${escapeHtml(o.name)}</option>`).join("")}</select><button data-assign-org="${item.id}">Bổ sung đơn vị</button>`);
    }
    if (canReceive && item.status === "CHO_TIEP_NHAN") actions.push(`<button data-receive="${item.id}">Xác nhận tiếp nhận</button>`);
    if (state.auth.role === "TRUONG_KHOA" && item.status === "CHO_DUYET") actions.push(`<button data-decision="${item.id}" data-approve="true">Duyệt</button><button class="danger" data-decision="${item.id}" data-approve="false">Từ chối</button>`);
    return `<tr><td>${item.id}</td><td>${escapeHtml(item.studentCode)} · ${escapeHtml(item.studentName)}</td><td>${escapeHtml(item.roundName)}</td><td>${escapeHtml(item.organisationName)}</td><td>${escapeHtml(item.position)}</td><td>${escapeHtml(item.advisorName || "Chưa phân công")}</td><td>${statusPill(item.status)}</td><td><div class="row-actions">${actions.join("")}</div></td></tr>`;
  });
  $("#dossier-table").innerHTML = table(["Mã","Sinh viên","Đợt","Đơn vị","Vị trí","GVHD","Trạng thái","Thao tác"], rows);
  root.querySelectorAll("[data-assign-advisor]").forEach(button=>button.addEventListener("click",async()=>{
    const value=root.querySelector(`[data-advisor-for="${button.dataset.assignAdvisor}"]`).value;
    if (!value) {notify("Chọn GVHD trước khi phân công.",true);return;}
    try{await api(`/api/dossiers/${button.dataset.assignAdvisor}/advisor`,{method:"POST",body:{advisorAccountId:Number(value)}});notify("Đã phân công GVHD.");await openMenu(menuId);}catch(error){notify(error.message,true);}
  }));
  root.querySelectorAll("[data-assign-org]").forEach(button=>button.addEventListener("click",async()=>{
    const value=root.querySelector(`[data-org-for="${button.dataset.assignOrg}"]`).value;
    if (!value) {notify("Chọn đơn vị để xử lý hồ sơ.",true);return;}
    try{await api(`/api/dossiers/${button.dataset.assignOrg}/organisation`,{method:"POST",body:{organisationId:Number(value)}});notify("Đã bổ sung đơn vị, hồ sơ chuyển chờ duyệt.");await openMenu(menuId);}catch(error){notify(error.message,true);}
  }));
  root.querySelectorAll("[data-receive]").forEach(button=>button.addEventListener("click",async()=>{
    try{await api(`/api/dossiers/${button.dataset.receive}/intake`,{method:"POST"});notify("Đã xác nhận tiếp nhận hồ sơ.");await openMenu(menuId);}catch(error){notify(error.message,true);}
  }));
  root.querySelectorAll("[data-decision]").forEach(button=>button.addEventListener("click",async()=>{
    const approve=button.dataset.approve==="true";
    const reason=approve?"":await requestText("Từ chối hồ sơ", "Hồ sơ cần có lý do để sinh viên biết nội dung cần khắc phục.", "Lý do từ chối");
    if(!approve && !reason) return;
    try{await api(`/api/dossiers/${button.dataset.decision}/decision`,{method:"POST",body:{approve,reason}});notify(approve?"Đã duyệt hồ sơ.":"Đã từ chối hồ sơ.");await openMenu(menuId);}catch(error){notify(error.message,true);}
  }));
}

const gradeDefaults = [
  {name:"Chuyên cần",maximum:10,weight:10}, {name:"Bài tập",maximum:10,weight:20},
  {name:"Giữa kỳ",maximum:10,weight:30}, {name:"Cuối kỳ",maximum:10,weight:40}
];
const gradeStatus = value => ({NHAP:"Bản nháp",CHO_DUYET:"Chờ duyệt",TRA_LAI:"Cần chỉnh sửa",DA_DUYET:"Đã duyệt",DA_CONG_BO:"Đã công bố",
  DIEU_CHINH_NHAP:"Đang soạn điều chỉnh",TRA_LAI_DIEU_CHINH:"Điều chỉnh cần sửa",CHO_DUYET_DIEU_CHINH:"Chờ duyệt điều chỉnh",DA_DUYET_DIEU_CHINH:"Điều chỉnh đã duyệt"})[value] || value;
const gradeActionLabel = value => ({CAU_HINH_THANH_PHAN:"Cập nhật cơ cấu điểm",LUU_NHAP:"Lưu bản nháp",GUI_DUYET:"Gửi duyệt",
  DUYET:"Duyệt bảng điểm",TRA_LAI:"Trả lại chỉnh sửa",CONG_BO:"Công bố phiên bản",DE_NGHI_DIEU_CHINH:"Đề nghị điều chỉnh"})[value] || value;
const attendanceLabel = value => value === "VANG_CO_PHEP" ? "Vắng có lý do" : "Có điểm";
const displayedTotal = row => row.attendanceStatus === "VANG_CO_PHEP" ? "Vắng có lý do"
  : row.total == null ? "Chưa đủ điểm" : Number(row.total).toFixed(2);

function componentEditorRow(component = {name:"Thành phần mới",maximum:10,weight:10}) {
  return `<tr><td><input data-component-name value="${escapeHtml(component.name)}" maxlength="100" required></td>
    <td><input data-component-max type="number" min="0.01" max="10" step="0.01" value="${component.maximum}" required></td>
    <td><input data-component-weight type="number" min="0.01" max="100" step="0.01" value="${component.weight}" required></td>
    <td><button type="button" class="secondary small-button" data-component-remove>Gỡ</button></td></tr>`;
}

async function renderCourseGrades(root, selectedId = "") {
  const classes = await api("/api/lop-hoc-phan");
  root.innerHTML = intro("Nhập điểm học phần", "Cấu hình tiêu chí, ghi điểm và lý do vắng; tổng kết thang 10 được làm tròn 2 chữ số.")
    + `<div class="card"><div class="inline"><label style="min-width:300px;flex:1">Lớp được phân công<select id="grade-class">${classes.map(c=>`<option value="${c.id}" ${String(c.id)===String(selectedId)?"selected":""}>${escapeHtml(c.code)} · ${escapeHtml(c.course.name)}</option>`).join("")}</select></label><button id="grade-load" class="secondary">Tải bảng điểm</button></div></div><div id="grade-workspace"></div>`;
  if (!classes.length) { root.querySelector("#grade-workspace").innerHTML='<div class="card empty">Bạn chưa được phân công lớp học phần.</div>'; return; }
  const select = root.querySelector("#grade-class");
  const load = async () => {
    const classId = Number(select.value); const panel = root.querySelector("#grade-workspace");
    panel.innerHTML='<div class="empty">Đang tải bảng điểm…</div>';
    try {
      const sheet = await api(`/api/lop-hoc-phan/${classId}/bang-diem`);
      const components = sheet.components.length ? sheet.components : gradeDefaults;
      const editable = ["NHAP","TRA_LAI","DIEU_CHINH_NHAP","TRA_LAI_DIEU_CHINH"].includes(sheet.status);
      const className = classes.find(c=>c.id===classId)?.code || "Lớp học phần";
      panel.innerHTML = `<div class="card grade-sheet-head"><div><span class="eyebrow">BẢNG ĐIỂM HỌC PHẦN</span><h3>${escapeHtml(className)}</h3></div>${statusPill(sheet.status)}
        ${sheet.status === "DA_CONG_BO" && state.auth.role === "GIANG_VIEN_HUONG_DAN" ? `<button id="grade-adjust" class="secondary">Đề nghị điều chỉnh</button>` : ""}</div>
        ${sheet.publishedSnapshot ? `<div class="notice-banner"><strong>Phiên bản ${sheet.publishedSnapshot.revision} vẫn đang được công bố.</strong> Bản điều chỉnh chỉ thay thế khi Phòng Đào tạo duyệt và công bố. Lý do: ${escapeHtml(sheet.adjustmentReason)}</div>` : ""}
        ${sheet.adjustmentReason && !sheet.publishedSnapshot ? `<div class="notice-banner"><strong>Lý do điều chỉnh:</strong> ${escapeHtml(sheet.adjustmentReason)}</div>` : ""}
        ${sheet.reviewComment?`<div class="notice-banner review-note"><strong>Phản hồi duyệt:</strong> ${escapeHtml(sheet.reviewComment)}</div>`:""}
        <div class="card"><form id="grade-config"><div class="section-heading"><div><h3>Cơ cấu đánh giá</h3><p class="hint">Tổng trọng số phải đúng 100%. Tối đa 20 thành phần, điểm tối đa theo thang 10.</p></div><button type="button" id="component-add" class="secondary" ${editable?"":"disabled"}>＋ Thêm thành phần</button></div>
        <div class="table-wrap"><table class="grade-config-table"><thead><tr><th>Thành phần</th><th>Điểm tối đa</th><th>Trọng số (%)</th><th></th></tr></thead><tbody>${components.map(componentEditorRow).join("")}</tbody></table></div><div class="form-actions"><button ${editable?"":"disabled"}>Lưu cơ cấu</button></div></form></div>
        <div class="card"><div class="section-heading"><div><h3>Danh sách điểm</h3><p class="hint">Điểm 0 là điểm hợp lệ. Ô trống là chưa nhập; vắng cần ghi lý do.</p></div><span class="pill">${sheet.rows.length} sinh viên</span></div><div class="table-wrap"><table class="grade-entry-table"><thead><tr><th>Mã SV</th><th>Sinh viên</th><th>Trạng thái</th><th>Lý do vắng</th>${components.map(c=>`<th>${escapeHtml(c.name)} · ${Number(c.maximum).toFixed(2)}</th>`).join("")}<th>Tổng / 10</th><th>Nhận xét</th></tr></thead><tbody>${sheet.rows.map(row=>`<tr data-student="${row.studentId}"><td>${escapeHtml(row.studentCode)}</td><td><strong>${escapeHtml(row.fullName)}</strong></td>
          <td><select data-attendance ${editable?"":"disabled"}><option value="CO_DIEM" ${row.attendanceStatus!=="VANG_CO_PHEP"?"selected":""}>Có điểm</option><option value="VANG_CO_PHEP" ${row.attendanceStatus==="VANG_CO_PHEP"?"selected":""}>Vắng có lý do</option></select></td>
          <td><input data-absence-reason maxlength="1000" placeholder="Nhập lý do" value="${escapeHtml(row.absenceReason||"")}" ${editable&&row.attendanceStatus==="VANG_CO_PHEP"?"":"disabled"}></td>
          ${components.map((c,i)=>`<td><input data-score="${i}" aria-label="${escapeHtml(row.fullName)} · ${escapeHtml(c.name)}" type="number" min="0" max="${c.maximum}" step="0.01" value="${row.scores[i]??""}" ${editable&&row.attendanceStatus!=="VANG_CO_PHEP"?"":"disabled"}></td>`).join("")}
          <td class="score-total">${escapeHtml(displayedTotal(row))}</td><td><input data-comment maxlength="4000" value="${escapeHtml(row.comments||"")}" ${editable?"":"disabled"}></td></tr>`).join("")}</tbody></table></div>
          <div class="form-actions"><button id="grade-save" ${editable?"":"disabled"}>Lưu bản nháp</button><button id="grade-submit" ${editable?"":"disabled"}>Gửi Phòng Đào tạo duyệt</button><button class="secondary" data-grade-history="${classId}">Xem lịch sử</button></div></div>`;

      root.querySelectorAll("[data-attendance]").forEach(select => select.addEventListener("change", () => {
        const row = select.closest("tr");
        const absent = select.value === "VANG_CO_PHEP";
        row.querySelector("[data-absence-reason]").disabled = !absent;
        row.querySelectorAll("[data-score]").forEach(input => input.disabled = absent);
      }));
      const componentRows = root.querySelector(".grade-config-table tbody");
      const removeComponent = event => {
        if (componentRows.querySelectorAll("[data-component-remove]").length <= 1) { notify("Cần giữ lại ít nhất một thành phần.", true); return; }
        event.currentTarget.closest("tr").remove();
      };
      componentRows.querySelectorAll("[data-component-remove]").forEach(button => button.addEventListener("click", removeComponent));
      root.querySelector("#component-add").addEventListener("click", () => {
        if (componentRows.children.length >= 20) { notify("Mỗi lớp có tối đa 20 thành phần đánh giá.", true); return; }
        componentRows.insertAdjacentHTML("beforeend", componentEditorRow());
        componentRows.lastElementChild.querySelector("[data-component-remove]").addEventListener("click", removeComponent);
      });
      root.querySelector("#grade-config").addEventListener("submit", async event=>{
        event.preventDefault(); const button=event.currentTarget.querySelector(".form-actions button"); button.disabled=true;
        const next=[...event.currentTarget.querySelectorAll("tbody tr")].map(row=>({name:row.querySelector("[data-component-name]").value.trim(),maximum:Number(row.querySelector("[data-component-max]").value),weight:Number(row.querySelector("[data-component-weight]").value)}));
        try{
          const removed=sheet.components.filter(component=>!next.some(item=>item.name.toLocaleLowerCase()===component.name.toLocaleLowerCase()));
          const hasScores=sheet.rows.some(row=>row.scores.some(score=>score!=null));
          if(removed.length&&next.length<sheet.components.length&&hasScores&&!await confirmDialog("Gỡ thành phần điểm", `Điểm đã nhập ở thành phần ${removed.map(item=>item.name).join(", ")} sẽ bị bỏ khỏi bản nháp. Bạn có muốn tiếp tục?`, true))return;
          await api(`/api/lop-hoc-phan/${classId}/bang-diem/thanh-phan`,{method:"PUT",body:{revision:sheet.revision,components:next}});notify("Đã lưu cấu hình thành phần.");await load();
        }catch(error){notify(error.message,true);}finally{button.disabled=false;}
      });
      const save = async () => {
        const rows=[...root.querySelectorAll("#grade-workspace tbody tr[data-student]")].map(row=>{
          const attendanceStatus=row.querySelector("[data-attendance]").value;
          return {studentId:Number(row.dataset.student),attendanceStatus,
            scores:[...row.querySelectorAll("[data-score]")].map(input=>attendanceStatus==="VANG_CO_PHEP"||input.value.trim()===""?null:Number(input.value)),
            absenceReason:row.querySelector("[data-absence-reason]").value,comments:row.querySelector("[data-comment]").value};
        });
        return api(`/api/lop-hoc-phan/${classId}/bang-diem`,{method:"PUT",body:{revision:sheet.revision,rows}});
      };
      root.querySelector("#grade-save").addEventListener("click",async()=>{try{await save();notify("Đã lưu nháp bảng điểm.");await load();}catch(error){notify(error.message,true);}});
      root.querySelector("#grade-submit").addEventListener("click",async()=>{try{const saved=await save();await api(`/api/lop-hoc-phan/${classId}/bang-diem/gui-duyet`,{method:"POST",body:{revision:saved.revision}});notify("Đã gửi bảng điểm cho Phòng Đào tạo.");await load();}catch(error){notify(error.message,true);}});
      root.querySelector("#grade-adjust")?.addEventListener("click",async()=>{
        const reason=await requestText("Đề nghị điều chỉnh điểm", "Bản đang công bố vẫn giữ nguyên cho đến khi Phòng Đào tạo duyệt và công bố phiên bản mới.", "Lý do điều chỉnh");
        if(!reason)return;
        try{await api(`/api/lop-hoc-phan/${classId}/bang-diem/dieu-chinh`,{method:"POST",body:{revision:sheet.revision,reason}});notify("Đã tạo bản điều chỉnh. Bản cũ vẫn đang được công bố.");await load();}
        catch(error){notify(error.message,true);}
      });
      root.querySelector("[data-grade-history]")?.addEventListener("click",async()=>{
        try{const history=await api(`/api/bang-diem/${classId}/lich-su`);await showGradeHistory(history);}
        catch(error){notify(error.message,true);}
      });
    } catch(error) { panel.innerHTML=`<div class="card empty">${escapeHtml(error.message)}</div>`; }
  };
  root.querySelector("#grade-load").addEventListener("click",load); select.addEventListener("change",load); await load();
}

async function renderGradeReview(root) {
  const [pending, classes] = await Promise.all([api("/api/bang-diem/cho-duyet"),api("/api/lop-hoc-phan")]);
  const classById=new Map(classes.map(c=>[c.id,c]));
  root.innerHTML=intro("Duyệt và công bố điểm","Kiểm tra bảng điểm, trả lại nếu cần chỉnh sửa, sau khi duyệt mới công bố cho sinh viên.")
    +`<div id="grade-review-list"></div>`;
  const list=root.querySelector("#grade-review-list");
  if(!pending.length){list.innerHTML='<div class="card empty">Không có bảng điểm chờ duyệt hoặc chờ công bố.</div>';return;}
  list.innerHTML=pending.map(sheet=>{
    const c=classById.get(sheet.classId),status=sheet.status;
    const waiting=status==="CHO_DUYET"||status==="CHO_DUYET_DIEU_CHINH";
    const approved=status==="DA_DUYET"||status==="DA_DUYET_DIEU_CHINH";
    const isAdjustment=status.endsWith("DIEU_CHINH");
    const rows=sheet.rows.map(r=>{
      const components=sheet.components.map((component,index)=>`${escapeHtml(component.name)}: ${r.scores[index]==null?"—":Number(r.scores[index]).toFixed(2)}`).join(" · ");
      return `<tr><td>${escapeHtml(r.studentCode)}</td><td>${escapeHtml(r.fullName)}</td><td>${escapeHtml(components||"—")}</td><td>${escapeHtml(displayedTotal(r))}</td><td>${r.attendanceStatus==="VANG_CO_PHEP"?escapeHtml(r.absenceReason):escapeHtml(r.comments||"—")}</td></tr>`;
    });
    return `<div class="card review-card"><div class="section-heading"><div><span class="eyebrow">${isAdjustment?"ĐIỀU CHỈNH":"BẢNG ĐIỂM"} · PHIÊN BẢN ${sheet.revision}</span><h3>${escapeHtml(c?.code||`Lớp ${sheet.classId}`)} · ${escapeHtml(c?.course.name||"")}</h3></div>${statusPill(status)}</div>
      ${sheet.adjustmentReason?`<div class="notice-banner"><strong>Lý do đề nghị:</strong> ${escapeHtml(sheet.adjustmentReason)}${sheet.publishedSnapshot?`<br><strong>Điểm đang công bố:</strong> Phiên ${sheet.publishedSnapshot.revision} · ${escapeHtml(sheet.publishedSnapshot.publishedAt||"")}`:""}</div>`:""}
      ${sheet.reviewComment?`<div class="notice-banner review-note"><strong>Phản hồi:</strong> ${escapeHtml(sheet.reviewComment)}</div>`:""}
      ${table(["Mã SV","Sinh viên","Điểm thành phần","Điểm tổng","Nhận xét / lý do vắng"],rows)}
      <div class="form-actions">${waiting?`<button data-grade-action="approve" data-id="${sheet.classId}" data-revision="${sheet.revision}">Duyệt</button><button class="danger" data-grade-action="return" data-id="${sheet.classId}" data-revision="${sheet.revision}">Trả lại</button>`:""}${approved?`<button data-grade-action="publish" data-id="${sheet.classId}" data-revision="${sheet.revision}">Công bố phiên bản ${sheet.revision}</button>`:""}<button class="secondary" data-grade-history="${sheet.classId}">Lịch sử phiên bản</button></div></div>`;
  }).join("");
  list.querySelectorAll("[data-grade-action]").forEach(button=>button.addEventListener("click",async()=>{
    const id=button.dataset.id,revision=Number(button.dataset.revision),action=button.dataset.gradeAction;
    try{
      if(action==="publish"){
        if(!await confirmDialog("Công bố bảng điểm", "Sinh viên sẽ nhìn thấy phiên bản này sau khi công bố."))return;
        await api(`/api/bang-diem/${id}/cong-bo`,{method:"POST",body:{revision}});notify("Đã công bố điểm cho sinh viên.");
      }else{
        const approve=action==="approve";
        const reason=approve?"":await requestText("Trả lại bảng điểm", "Ghi rõ nội dung cần giảng viên chỉnh sửa.", "Lý do trả lại");
        if(!approve&&!reason)return;
        await api(`/api/bang-diem/${id}/quyet-dinh`,{method:"POST",body:{revision,approve,reason}});notify(approve?"Đã duyệt bảng điểm.":"Đã trả lại bảng điểm.");
      }
      await renderGradeReview(root);
    }catch(error){notify(error.message,true);}
  }));
  list.querySelectorAll("[data-grade-history]").forEach(button=>button.addEventListener("click",async()=>{try{await showGradeHistory(await api(`/api/bang-diem/${button.dataset.gradeHistory}/lich-su`));}catch(error){notify(error.message,true);}}));
}

async function showGradeHistory(history) {
  if(!history.length){await showInformation("Lịch sử bảng điểm", '<div class="empty">Chưa có lịch sử thao tác.</div>');return;}
  const entries=history.slice(0,30).map((item,index)=>{
    const previous=history[index+1]?.snapshot;
    const changes=item.snapshot.rows.map(row=>{
      const old=previous?.rows.find(candidate=>candidate.studentId===row.studentId);
      const oldValue=old?displayedTotal(old):"—",newValue=displayedTotal(row);
      const oldStatus=old?attendanceLabel(old.attendanceStatus):"—",newStatus=attendanceLabel(row.attendanceStatus);
      return `<tr><td>${escapeHtml(row.studentCode)}</td><td>${escapeHtml(row.fullName)}</td><td>${escapeHtml(oldStatus)} · ${escapeHtml(oldValue)}</td><td>${escapeHtml(newStatus)} · ${escapeHtml(newValue)}</td></tr>`;
    }).join("");
    return `<details class="history-entry"><summary><strong>Phiên ${item.revision}</strong><span>${escapeHtml(gradeActionLabel(item.action))} · ${escapeHtml(item.at||"")}</span><span>Tài khoản ${item.actorId}</span></summary>
      <p class="hint">Trạng thái sau thao tác: ${escapeHtml(gradeStatus(item.snapshot.status))}${item.snapshot.adjustmentReason?` · Lý do: ${escapeHtml(item.snapshot.adjustmentReason)}`:""}</p>
      ${table(["Mã SV","Sinh viên","Trước","Sau"],changes)}</details>`;
  }).join("");
  await showInformation("Lịch sử và giá trị trước · sau", `<div class="history-list">${entries}</div>`);
}

async function renderGradeStats(root) {
  const classes=await api("/api/lop-hoc-phan");
  root.innerHTML=intro("Thống kê điểm","Số sinh viên có/chưa có điểm phản ánh đúng danh sách lớp. Tỷ lệ đạt chỉ hiện khi nhập ngưỡng đạt.")
    +`<div class="card"><div class="form-grid"><label>Lớp học phần<select id="stats-class">${classes.map(c=>`<option value="${c.id}">${escapeHtml(c.code)} · ${escapeHtml(c.course.name)}</option>`).join("")}</select></label><label>Ngưỡng đạt (0–10, tùy chọn)<input id="stats-threshold" type="number" min="0" max="10" step="0.01" placeholder="Ví dụ: 5"></label><div class="form-actions"><button id="stats-load">Xem thống kê</button></div></div></div><div id="stats-result"></div>`;
  if(!classes.length){root.querySelector("#stats-result").innerHTML='<div class="card empty">Chưa có lớp học phần.</div>';return;}
  root.querySelector("#stats-load").addEventListener("click",async()=>{const classId=Number(root.querySelector("#stats-class").value),threshold=root.querySelector("#stats-threshold").value;try{const data=await api(`/api/bang-diem/${classId}/thong-ke${threshold===""?"":`?nguongDat=${encodeURIComponent(threshold)}`}`);root.querySelector("#stats-result").innerHTML=`<div class="stats-grid"><div class="stat-card"><span>Tổng sinh viên</span><strong>${data.totalStudents}</strong></div><div class="stat-card"><span>Đã có điểm</span><strong>${data.withGrade}</strong></div><div class="stat-card"><span>Chưa nhập đủ</span><strong>${data.withoutGrade}</strong></div><div class="stat-card"><span>Vắng có lý do</span><strong>${data.excusedAbsent}</strong></div><div class="stat-card"><span>Đạt theo ngưỡng</span><strong>${threshold===""?"—":data.passed}</strong></div><div class="stat-card"><span>Tỷ lệ đạt</span><strong>${data.passRate==null?"—":`${Number(data.passRate).toFixed(2)}%`}</strong></div></div><p class="hint stats-note">${threshold===""?"Chưa áp dụng ngưỡng đạt; nhập ngưỡng theo quy chế đã thống nhất để tính tỷ lệ.":`Tính trên ${data.withGrade} sinh viên có điểm, với ngưỡng ${Number(data.passingThreshold).toFixed(2)} / 10.`}</p>`;}catch(error){notify(error.message,true);}});
}

$("#toggle-password").addEventListener("click",()=>{
  const input=$("#password"); const show=input.type==="password"; input.type=show?"text":"password"; $("#toggle-password").textContent=show?"Ẩn":"Hiện";
});
$("#login-form").addEventListener("submit",async event=>{
  event.preventDefault(); const button=event.currentTarget.querySelector("button[type=submit]"); button.disabled=true;
  try{
    const auth=await api("/api/auth/login",{method:"POST",body:{username:$("#username").value.trim(),password:$("#password").value}});
    $("#password").value="";
    showApp(auth);
    notify(`Đăng nhập thành công. Xin chào ${auth.name}.`);
  }
  catch(error){
    $("#password").value="";
    notify(error.message || "Đăng nhập thất bại.", true);
  }finally{button.disabled=false;}
});
$("#logout").addEventListener("click",()=>signOut());

(async function boot(){
  const token=sessionStorage.getItem("internship-token");
  if(!token){showLogin();return;}
  state.auth={token};
  try{showApp(await api("/api/auth/me"));}catch{signOut(false);}
})();

const unitTypeLabels={KHOA:"Khoa",PHONG_DAO_TAO:"Phòng Đào tạo",PHONG_CTSV:"Phòng Công tác sinh viên",HANH_CHINH:"Hành chính",BAN_GIAM_HIEU:"Ban Giám hiệu",KHAC:"Đơn vị khác"};
const accountRoleLabels={SINH_VIEN:"Sinh viên",GIAO_VU:"Giáo vụ",PHO_KHOA:"Phó khoa",TRUONG_KHOA:"Trưởng khoa",NHAN_VIEN_DAO_TAO:"Nhân viên Phòng Đào tạo",PHO_PHONG_DAO_TAO:"Phó phòng Đào tạo",NHAN_VIEN_CTSV:"Nhân viên CTSV",PHO_PHONG_CTSV:"Phó phòng CTSV",HANH_CHINH:"Hành chính",BAN_GIAM_HIEU:"Ban Giám hiệu",GIANG_VIEN_HUONG_DAN:"Giảng viên hướng dẫn",DON_VI_THUC_TAP:"Đơn vị thực tập",NGUOI_TIEP_NHAN:"Người tiếp nhận",NGUOI_QUAN_LY_THUC_TAP:"Quản lý thực tập",NGUOI_HUONG_DAN:"Người hướng dẫn",QUAN_TRI:"Quản trị viên"};
const humanStatus=value=>({HOAT_DONG:"Đang hoạt động",NGUNG_HOAT_DONG:"Ngừng hoạt động",BI_KHOA:"Đã khóa",DANG_HOC:"Đang học",BAO_LUU:"Bảo lưu",THOI_HOC:"Thôi học",DA_TOT_NGHIEP:"Đã tốt nghiệp"})[value]||value||"—";
function formValue(form,name){return form.elements.namedItem(name)?.value??"";}
function emptyForm(form){form.reset();form.elements.namedItem("id").value="";}

async function renderAcademicUnits(root){
  const [units,faculties]=await Promise.all([api("/api/hoc-vu/don-vi"),api("/api/khoa")]);
  root.innerHTML=intro("Quản lý khoa và đơn vị","Thêm, chỉnh sửa và ngừng hoạt động khoa/phòng. Đơn vị đã được dùng trong hồ sơ sẽ được hệ thống giữ lại.")+
    `<div class="card"><h3>Thông tin đơn vị</h3><form id="unit-form" class="form-grid">
      <input name="id" type="hidden"><label>Loại đơn vị<select name="type">${Object.entries(unitTypeLabels).map(([key,label])=>`<option value="${key}">${label}</option>`).join("")}</select></label>
      <label>Mã khoa<input name="code" maxlength="30" placeholder="Ví dụ: CNTT"></label><label>Tên đơn vị<input name="name" maxlength="200" required></label>
      <div class="form-actions"><button>Lưu đơn vị</button><button type="button" id="unit-clear" class="secondary">Làm mới biểu mẫu</button></div></form></div>
      <div class="card">${table(["Mã","Tên đơn vị","Loại","Trạng thái","Thao tác"],units.map(u=>`<tr><td>${escapeHtml(u.code||"—")}</td><td>${escapeHtml(u.name)}</td><td>${escapeHtml(unitTypeLabels[u.type]||u.type)}</td><td>${escapeHtml(humanStatus(u.status))}</td><td><div class="row-actions"><button data-unit-edit="${u.id}" class="secondary">Sửa</button><button data-unit-toggle="${u.id}" data-next="${u.status==="HOAT_DONG"?"NGUNG_HOAT_DONG":"HOAT_DONG"}" class="secondary">${u.status==="HOAT_DONG"?"Ngừng hoạt động":"Kích hoạt"}</button></div></td></tr>`))}</div>`;
  const form=root.querySelector("#unit-form");
  form.elements.namedItem("type").addEventListener("change",()=>{const code=form.elements.namedItem("code");code.required=formValue(form,"type")==="KHOA";code.disabled=formValue(form,"type")!=="KHOA";});
  root.querySelector("#unit-clear").addEventListener("click",()=>emptyForm(form));
  form.addEventListener("submit",async event=>{event.preventDefault();const id=formValue(form,"id"),draft={type:formValue(form,"type"),code:formValue(form,"code").trim(),name:formValue(form,"name").trim()};try{await api(id?`/api/hoc-vu/don-vi/${id}`:"/api/hoc-vu/don-vi",{method:id?"PUT":"POST",body:draft});notify(id?"Đã cập nhật đơn vị.":"Đã tạo đơn vị.");await renderAcademicUnits(root);}catch(error){notify(error.message,true);}});
  root.querySelectorAll("[data-unit-edit]").forEach(button=>button.addEventListener("click",()=>{const item=units.find(u=>u.id===Number(button.dataset.unitEdit));form.elements.namedItem("id").value=item.id;form.elements.namedItem("type").value=item.type;form.elements.namedItem("code").value=item.code||"";form.elements.namedItem("name").value=item.name;form.elements.namedItem("type").dispatchEvent(new Event("change"));form.scrollIntoView({behavior:"smooth",block:"start"});}));
  root.querySelectorAll("[data-unit-toggle]").forEach(button=>button.addEventListener("click",async()=>{try{await api(`/api/hoc-vu/don-vi/${button.dataset.unitToggle}/status`,{method:"PUT",body:{status:button.dataset.next}});notify("Đã cập nhật trạng thái đơn vị.");await renderAcademicUnits(root);}catch(error){notify(error.message,true);}}));
}

async function renderInternshipUnits(root){
  const items=await api("/api/hoc-vu/don-vi-thuc-tap");
  root.innerHTML=intro("Đơn vị thực tập","Quản lý thông tin nơi tiếp nhận sinh viên. Ngừng hoạt động sẽ ẩn đơn vị khỏi lựa chọn đăng ký nhưng vẫn giữ hồ sơ cũ.")+
    `<div class="card"><h3>Thông tin đơn vị thực tập</h3><form id="org-form" class="form-grid"><input name="id" type="hidden"><label>Tên đơn vị<input name="name" maxlength="200" required></label><label>Người đại diện<input name="representative" maxlength="150" required></label><label>Số điện thoại<input name="phone" maxlength="20" required></label><label class="wide">Địa chỉ<input name="address" maxlength="300" required></label><div class="form-actions"><button>Lưu đơn vị</button><button type="button" id="org-clear" class="secondary">Làm mới biểu mẫu</button></div></form></div>
    <div class="card">${table(["Tên đơn vị","Địa chỉ","Người đại diện","Điện thoại","Trạng thái","Thao tác"],items.map(u=>`<tr><td>${escapeHtml(u.name)}</td><td>${escapeHtml(u.address)}</td><td>${escapeHtml(u.representative)}</td><td>${escapeHtml(u.phone)}</td><td>${escapeHtml(humanStatus(u.status))}</td><td><div class="row-actions"><button data-org-edit="${u.id}" class="secondary">Sửa</button><button data-org-toggle="${u.id}" data-next="${u.status==="HOAT_DONG"?"NGUNG_HOAT_DONG":"HOAT_DONG"}" class="secondary">${u.status==="HOAT_DONG"?"Ngừng hoạt động":"Kích hoạt"}</button></div></td></tr>`))}</div>`;
  const form=root.querySelector("#org-form");root.querySelector("#org-clear").addEventListener("click",()=>emptyForm(form));
  form.addEventListener("submit",async e=>{e.preventDefault();const id=formValue(form,"id"),body={name:formValue(form,"name").trim(),address:formValue(form,"address").trim(),representative:formValue(form,"representative").trim(),phone:formValue(form,"phone").trim()};try{await api(id?`/api/hoc-vu/don-vi-thuc-tap/${id}`:"/api/hoc-vu/don-vi-thuc-tap",{method:id?"PUT":"POST",body});notify("Đã lưu thông tin đơn vị.");await renderInternshipUnits(root);}catch(error){notify(error.message,true);}});
  root.querySelectorAll("[data-org-edit]").forEach(button=>button.addEventListener("click",()=>{const u=items.find(x=>x.id===Number(button.dataset.orgEdit));form.elements.namedItem("id").value=u.id;for(const key of ["name","address","representative","phone"])form.elements.namedItem(key).value=u[key];form.scrollIntoView({behavior:"smooth",block:"start"});}));
  root.querySelectorAll("[data-org-toggle]").forEach(button=>button.addEventListener("click",async()=>{try{await api(`/api/hoc-vu/don-vi-thuc-tap/${button.dataset.orgToggle}/status`,{method:"PUT",body:{status:button.dataset.next}});notify("Đã cập nhật trạng thái đơn vị.");await renderInternshipUnits(root);}catch(error){notify(error.message,true);}}));
}

async function renderManagedAccounts(root){
  const [accounts,units,orgs]=await Promise.all([api("/api/hoc-vu/tai-khoan"),api("/api/hoc-vu/don-vi"),api("/api/hoc-vu/don-vi-thuc-tap")]);
  const faculties=units.filter(u=>u.type==="KHOA"&&u.status==="HOAT_DONG");
  root.innerHTML=intro("Tài khoản và vai trò","Quản trị viên có thể cấp quyền, phạm vi hoạt động, đổi mật khẩu hoặc khóa tài khoản.")+
    `<div class="card"><h3>Thông tin tài khoản</h3><form id="account-form" class="form-grid"><input name="id" type="hidden"><label>Tên đăng nhập<input name="username" maxlength="100" required></label><label>Họ và tên<input name="fullName" maxlength="150" required></label><label>Email<input name="email" type="email" maxlength="200" required></label><label>Mật khẩu<input name="password" type="password" minlength="8" placeholder="Bắt buộc khi tạo; để trống để giữ nguyên"></label><label>Vai trò<select name="role">${Object.entries(accountRoleLabels).map(([v,l])=>`<option value="${v}">${l}</option>`).join("")}</select></label><label>Phạm vi khoa<select name="facultyId"><option value="">Toàn trường / không áp dụng</option>${faculties.map(f=>`<option value="${f.id}">${escapeHtml(f.name)}</option>`).join("")}</select></label><label>Phạm vi đơn vị thực tập<select name="internshipUnitId"><option value="">Không áp dụng</option>${orgs.filter(o=>o.status==="HOAT_DONG").map(o=>`<option value="${o.id}">${escapeHtml(o.name)}</option>`).join("")}</select></label><label>Trạng thái<select name="status"><option value="HOAT_DONG">Đang hoạt động</option><option value="BI_KHOA">Đã khóa</option></select></label><div class="form-actions"><button>Lưu tài khoản</button><button type="button" id="account-clear" class="secondary">Làm mới biểu mẫu</button></div></form></div>
    <div class="card">${table(["Tài khoản","Họ tên","Email","Vai trò","Phạm vi","Trạng thái","Thao tác"],accounts.map(a=>{const scope=a.facultyId?faculties.find(f=>f.id===a.facultyId)?.name: a.internshipUnitId?orgs.find(o=>o.id===a.internshipUnitId)?.name:"Toàn trường";return `<tr><td>${escapeHtml(a.username)}</td><td>${escapeHtml(a.fullName)}</td><td>${escapeHtml(a.email)}</td><td>${escapeHtml(accountRoleLabels[a.role]||a.role)}</td><td>${escapeHtml(scope||"—")}</td><td>${escapeHtml(humanStatus(a.status))}</td><td><button data-account-edit="${a.id}" class="secondary">Sửa / cấp quyền</button></td></tr>`;}))}</div>`;
  const form=root.querySelector("#account-form");const username=form.elements.namedItem("username");
  root.querySelector("#account-clear").addEventListener("click",()=>{emptyForm(form);username.readOnly=false;form.elements.namedItem("password").required=true;});
  form.addEventListener("submit",async e=>{e.preventDefault();const id=formValue(form,"id"),body={username:formValue(form,"username").trim(),fullName:formValue(form,"fullName").trim(),email:formValue(form,"email").trim(),password:formValue(form,"password"),role:formValue(form,"role"),facultyId:formValue(form,"facultyId")?Number(formValue(form,"facultyId")):null,internshipUnitId:formValue(form,"internshipUnitId")?Number(formValue(form,"internshipUnitId")):null,status:formValue(form,"status")};try{await api(id?`/api/hoc-vu/tai-khoan/${id}`:"/api/hoc-vu/tai-khoan",{method:id?"PUT":"POST",body});notify("Đã lưu tài khoản và vai trò.");await renderManagedAccounts(root);}catch(error){notify(error.message,true);}});
  root.querySelectorAll("[data-account-edit]").forEach(button=>button.addEventListener("click",()=>{const a=accounts.find(x=>x.id===Number(button.dataset.accountEdit));form.elements.namedItem("id").value=a.id;for(const key of ["username","fullName","email","role","status"])form.elements.namedItem(key).value=a[key];form.elements.namedItem("password").value="";form.elements.namedItem("password").required=false;username.readOnly=true;form.elements.namedItem("facultyId").value=a.facultyId||"";form.elements.namedItem("internshipUnitId").value=a.internshipUnitId||"";form.scrollIntoView({behavior:"smooth",block:"start"});}));
}

async function renderStudentProfiles(root,query=""){
  const [units,students]=await Promise.all([api("/api/hoc-vu/don-vi"),api(`/api/hoc-vu/sinh-vien${query?`?q=${encodeURIComponent(query)}`:""}`)]);
  const faculties=units.filter(u=>u.type==="KHOA"&&u.status==="HOAT_DONG");
  root.innerHTML=intro("Hồ sơ sinh viên","Tra cứu theo mã, tên, lớp hoặc ngành; cập nhật thông tin học tập và tạo tài khoản sinh viên mới.")+
    `<div class="card"><form id="student-search" class="inline"><input name="q" value="${escapeHtml(query)}" placeholder="Mã SV, họ tên, lớp, ngành"><button>Tìm kiếm</button></form></div>
    <div class="card"><h3>Thông tin sinh viên</h3><form id="student-form" class="form-grid"><input name="id" type="hidden"><label>Tên đăng nhập<input name="username" maxlength="100" required></label><label>Mật khẩu<input name="password" type="password" minlength="8" placeholder="Bắt buộc khi tạo; để trống để giữ nguyên"></label><label>Họ và tên<input name="fullName" maxlength="150" required></label><label>Email<input name="email" type="email" maxlength="200" required></label><label>Mã sinh viên<input name="studentCode" maxlength="30" required></label><label>Khoa<select name="facultyId" required>${faculties.map(f=>`<option value="${f.id}">${escapeHtml(f.name)}</option>`).join("")}</select></label><label>Lớp<input name="className" maxlength="50" required></label><label>Ngành<input name="major" maxlength="100" required></label><label>Ngày sinh<input name="birthDate" type="date" required></label><label>Trạng thái học tập<select name="studyStatus"><option value="DANG_HOC">Đang học</option><option value="BAO_LUU">Bảo lưu</option><option value="THOI_HOC">Thôi học</option><option value="DA_TOT_NGHIEP">Đã tốt nghiệp</option></select></label><div class="form-actions"><button>Lưu hồ sơ</button><button type="button" id="student-clear" class="secondary">Làm mới biểu mẫu</button></div></form></div>
    <div class="card">${table(["Mã SV","Sinh viên","Tài khoản","Khoa","Lớp","Ngành","Ngày sinh","Tình trạng","Thao tác"],students.map(s=>`<tr><td>${escapeHtml(s.studentCode)}</td><td>${escapeHtml(s.fullName)}</td><td>${escapeHtml(s.username)}</td><td>${escapeHtml(s.facultyName)}</td><td>${escapeHtml(s.className)}</td><td>${escapeHtml(s.major)}</td><td>${escapeHtml(s.birthDate)}</td><td>${escapeHtml(humanStatus(s.studyStatus))} · ${escapeHtml(humanStatus(s.accountStatus))}</td><td><button data-student-edit="${s.id}" class="secondary">Chi tiết / sửa</button></td></tr>`))}</div>`;
  root.querySelector("#student-search").addEventListener("submit",e=>{e.preventDefault();renderStudentProfiles(root,formValue(e.currentTarget,"q").trim());});
  const form=root.querySelector("#student-form"),username=form.elements.namedItem("username");
  root.querySelector("#student-clear").addEventListener("click",()=>{emptyForm(form);username.readOnly=false;form.elements.namedItem("password").required=true;});
  form.addEventListener("submit",async e=>{e.preventDefault();const id=formValue(form,"id"),body={username:formValue(form,"username").trim(),password:formValue(form,"password"),fullName:formValue(form,"fullName").trim(),email:formValue(form,"email").trim(),studentCode:formValue(form,"studentCode").trim(),facultyId:Number(formValue(form,"facultyId")),className:formValue(form,"className").trim(),major:formValue(form,"major").trim(),birthDate:formValue(form,"birthDate"),studyStatus:formValue(form,"studyStatus")};try{await api(id?`/api/hoc-vu/sinh-vien/${id}`:"/api/hoc-vu/sinh-vien",{method:id?"PUT":"POST",body});notify("Đã lưu hồ sơ sinh viên.");await renderStudentProfiles(root,query);}catch(error){notify(error.message,true);}});
  root.querySelectorAll("[data-student-edit]").forEach(button=>button.addEventListener("click",()=>{const s=students.find(x=>x.id===Number(button.dataset.studentEdit));form.elements.namedItem("id").value=s.id;for(const key of ["username","fullName","email","studentCode","className","major","birthDate","studyStatus"])form.elements.namedItem(key).value=s[key];form.elements.namedItem("facultyId").value=s.facultyId;form.elements.namedItem("password").value="";form.elements.namedItem("password").required=false;username.readOnly=true;form.scrollIntoView({behavior:"smooth",block:"start"});}));
}
