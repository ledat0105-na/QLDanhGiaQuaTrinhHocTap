const $ = (selector) => document.querySelector(selector);
const state = { auth: null, activeMenu: "", toastTimer: null };

const titles = {
  results: "Điểm và nhận xét", registration: "Đăng ký thực tập", "my-dossiers": "Hồ sơ của tôi", assigned: "Hồ sơ được phân công",
  review: "Duyệt hồ sơ", "missing-unit": "Hồ sơ thiếu đơn vị", rounds: "Kế hoạch và đợt",
  eligibility: "Xét điều kiện", intake: "Tiếp nhận và phân công", monitoring: "Theo dõi hồ sơ", dossiers: "Hồ sơ"
};

function escapeHtml(value) {
  return String(value ?? "").replace(/[&<>"']/g, c => ({"&":"&amp;","<":"&lt;",">":"&gt;","\"":"&quot;","'":"&#39;"}[c]));
}

function notify(message, isError = false) {
  const toast = $("#toast");
  toast.textContent = message;
  toast.classList.toggle("error", isError);
  toast.classList.remove("hidden");
  clearTimeout(state.toastTimer);
  state.toastTimer = setTimeout(() => toast.classList.add("hidden"), 3800);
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
    else await renderDossiers(content, id);
  } catch (error) { content.innerHTML = `<div class="card empty">${escapeHtml(error.message)}</div>`; }
}

function intro(title, description) {
  return `<div class="page-intro"><h2>${escapeHtml(title)}</h2><p>${escapeHtml(description)}</p></div>`;
}

function statusPill(status) {
  const style = status === "DAT" || status === "DA_PHE_DUYET" || status === "DA_TIEP_NHAN" || status === "DANG_THUC_TAP" ? "good"
    : status === "TU_CHOI" || status === "KHONG_DAT" || status === "HUY" ? "bad" : "wait";
  const label = ({NHAP:"Nháp",CHO_PHE_DUYET:"Chờ Trưởng khoa duyệt",DA_PHE_DUYET:"Đã duyệt",
    MO_DANG_KY:"Đang mở đăng ký",DONG_DANG_KY:"Đã đóng đăng ký",KET_THUC:"Đã kết thúc",
    TU_CHOI:"Từ chối",HUY:"Đã hủy",DAT:"Đạt",KHONG_DAT:"Không đạt",
    CHO_GOI_DON_VI:"Chờ hỗ trợ đơn vị",CHO_DUYET:"Chờ duyệt hồ sơ",
    CHO_TIEP_NHAN:"Chờ tiếp nhận",DA_TIEP_NHAN:"Đã tiếp nhận",DANG_THUC_TAP:"Đang thực tập"})[status] || status;
  return `<span class="pill ${style}">${escapeHtml(label)}</span>`;
}

function table(headers, rows) {
  if (!rows.length) return '<div class="empty">Chưa có dữ liệu.</div>';
  return `<div class="table-wrap"><table><thead><tr>${headers.map(h=>`<th>${escapeHtml(h)}</th>`).join("")}</tr></thead><tbody>${rows.join("")}</tbody></table></div>`;
}

async function renderResults(root) {
  const results = await api("/api/me/ket-qua");
  root.innerHTML = intro("Điểm và nhận xét", "Kết quả chỉ hiển thị sau khi Phòng Đào tạo đã ghi nhận và công bố.");
  if (!results.length) {
    root.innerHTML += '<div class="card empty">Chưa có kết quả được công bố.</div>';
    return;
  }
  const rows = results.map(item => `<tr><td>${escapeHtml(item.semester)}</td><td>${escapeHtml(item.schoolYear)}</td>
    <td>${escapeHtml(item.roundName)}</td><td>${Number(item.score).toFixed(2)}</td>
    <td>${escapeHtml(item.conclusion === "DAT" ? "Đạt" : "Chưa đạt")}</td>
    <td>${escapeHtml(item.comments || "Chưa có nhận xét.").replace(/\n/g, "<br>")}</td></tr>`);
  root.innerHTML += `<div class="card">${table(["Học kỳ","Năm học","Đợt thực tập","Điểm","Kết luận","Nhận xét"], rows)}</div>`;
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
    if (button.dataset.status === "TU_CHOI" && !window.confirm("Bạn có chắc muốn từ chối đợt này?")) return;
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
    const approve=button.dataset.approve==="true"; const reason=approve?"":prompt("Nhập lý do từ chối hồ sơ:");
    if(!approve && !reason) return;
    try{await api(`/api/dossiers/${button.dataset.decision}/decision`,{method:"POST",body:{approve,reason}});notify(approve?"Đã duyệt hồ sơ.":"Đã từ chối hồ sơ.");await openMenu(menuId);}catch(error){notify(error.message,true);}
  }));
}

$("#toggle-password").addEventListener("click",()=>{
  const input=$("#password"); const show=input.type==="password"; input.type=show?"text":"password"; $("#toggle-password").textContent=show?"Ẩn":"Hiện";
});
$("#login-form").addEventListener("submit",async event=>{
  event.preventDefault(); const button=event.currentTarget.querySelector("button[type=submit]"); button.disabled=true;
  try{
    const auth=await api("/api/auth/login",{method:"POST",body:{username:$("#username").value.trim(),password:$("#password").value}});
    $("#password").value="";
    window.alert(`Đăng nhập thành công. Xin chào ${auth.name}.`);
    showApp(auth);
  }
  catch(error){
    $("#password").value="";
    window.alert(error.message || "Đăng nhập thất bại.");
  }finally{button.disabled=false;}
});
$("#logout").addEventListener("click",()=>signOut());

(async function boot(){
  const token=sessionStorage.getItem("internship-token");
  if(!token){showLogin();return;}
  state.auth={token};
  try{showApp(await api("/api/auth/me"));}catch{signOut(false);}
})();
