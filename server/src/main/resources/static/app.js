const $ = (selector) => document.querySelector(selector);
const state = { auth: null, activeMenu: "dashboard", toastTimer: null, recordClose: null };

const titles = { preliminary:"Xét sơ bộ và bàn giao", "workflow-process":"Xử lý và bàn giao hồ sơ", executive:"Điều hành Ban Giám hiệu",
  dashboard: "Tổng quan",
  results: "Điểm và nhận xét", registration: "Đăng ký thực tập", "my-dossiers": "Hồ sơ của tôi", assigned: "Hồ sơ được phân công",
  review: "Duyệt hồ sơ", "missing-unit": "Hồ sơ thiếu đơn vị", rounds: "Kế hoạch và đợt",
  eligibility: "Xét điều kiện", intake: "Tiếp nhận và phân công", "unit-intake": "Tiếp nhận thực tập tại đơn vị", monitoring: "Theo dõi hồ sơ", dossiers: "Hồ sơ",
  "course-grades": "Nhập điểm học phần", "grade-review": "Duyệt và công bố điểm", "grade-stats": "Thống kê điểm",
  "academic-units": "Đơn vị học vụ", "internship-units": "Đơn vị thực tập", accounts: "Tài khoản và vai trò", students: "Hồ sơ sinh viên",
  notices: "Thông báo và công văn", documents: "Văn bản và ký duyệt", "home-content": "Ảnh trang chủ"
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

function showDialog({title, message = "", bodyHtml = "", inputLabel = "", inputPlaceholder = "", inputType = "textarea",
  inputRequired = false, confirmLabel = "Xác nhận", cancelLabel = "Hủy", closeOnly = false, danger = false}) {
  return new Promise(resolve => {
    const host = $("#dialog-host");
    const field = inputLabel ? `<label class="dialog-field">${escapeHtml(inputLabel)}
      ${inputType === "date" ? '<input data-dialog-input type="date">' : `<textarea data-dialog-input rows="4" maxlength="4000" placeholder="${escapeHtml(inputPlaceholder)}"></textarea>`}
      <span class="dialog-validation hidden">Vui lòng nhập hoặc chọn dữ liệu trước khi tiếp tục.</span></label>` : "";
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

async function requestDate(title, message, inputLabel = "Ngày", required = true) {
  const result = await showDialog({title, message, inputLabel, inputType: "date", inputRequired: required,
    confirmLabel: "Xác nhận"});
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

function showHome() {
  $("#app-screen").classList.add("hidden");
  $("#login-screen").classList.add("hidden");
  $("#home-screen").classList.remove("hidden");
  window.scrollTo({top: 0, behavior: "smooth"});
}

function showLogin() {
  closePublicLookup();
  $("#home-screen").classList.add("hidden");
  $("#app-screen").classList.add("hidden");
  $("#login-screen").classList.remove("hidden");
  window.scrollTo({top: 0, behavior: "smooth"});
  $("#username").focus();
}

function showApp(auth) {
  state.auth = auth;
  sessionStorage.setItem("internship-token", auth.token);
  $("#home-screen").classList.add("hidden");
  $("#login-screen").classList.add("hidden");
  $("#app-screen").classList.remove("hidden");
  $("#user-badge").textContent = `${auth.name} · ${roleLabel(auth.role)}`;
  const menu = $("#menu");
  menu.innerHTML = "";
  const overview = document.createElement("button");
  overview.textContent = "Tổng quan";
  overview.dataset.menu = "dashboard";
  overview.addEventListener("click", () => openMenu("dashboard"));
  menu.append(overview);
  for (const item of auth.menu || []) {
    const button = document.createElement("button");
    button.textContent = item.label;
    button.dataset.menu = item.id;
    button.addEventListener("click", () => openMenu(item.id));
    menu.append(button);
  }
  openMenu(auth.role === "BAN_GIAM_HIEU" ? "executive" : "dashboard");
}

function roleLabel(role) {
  return ({SINH_VIEN:"Sinh viên",GIANG_VIEN_HUONG_DAN:"Giảng viên hướng dẫn",NGUOI_HUONG_DAN:"Giảng viên hướng dẫn",
    NHAN_VIEN_DAO_TAO:"Phòng Đào tạo",GIAO_VU:"Giáo vụ Khoa",PHO_KHOA:"Phó khoa",PHO_PHONG_DAO_TAO:"Phó phòng Đào tạo",
    NHAN_VIEN_CTSV:"Phòng CTSV",PHO_PHONG_CTSV:"Phòng CTSV",TRUONG_KHOA:"Trưởng khoa",QUAN_TRI:"Quản trị viên",
    DON_VI_THUC_TAP:"Đơn vị thực tập",NGUOI_TIEP_NHAN:"Người tiếp nhận",NGUOI_QUAN_LY_THUC_TAP:"Quản lý thực tập",
    NGUOI_HUONG_DAN:"Người hướng dẫn tại đơn vị",CTSV:"Phòng Công tác sinh viên",
    BAN_GIAM_HIEU:"Ban Giám hiệu",HANH_CHINH:"Phòng Hành chính"})[role] || role;
}

async function signOut(callServer = true) {
  if (callServer && state.auth?.token) { try { await api("/api/auth/logout", {method:"POST"}); } catch {} }
  state.auth = null;
  state.activeMenu = "dashboard";
  sessionStorage.removeItem("internship-token");
  showHome();
}

async function openMenu(id) {
  state.activeMenu = id;
  $("#page-title").textContent = titles[id] || "Tổng quan";
  document.querySelectorAll("#menu button").forEach(button => button.classList.toggle("active", button.dataset.menu === id));
  const content = $("#content");
  content.innerHTML = '<div class="empty">Đang tải…</div>';
  try {
    if (id === "dashboard") await renderDashboard(content);
    else if (id === "preliminary") await renderPreliminaryProcess(content);
    else if (id === "workflow-process") await renderWorkflowProcess(content);
    else if (id === "executive") await renderExecutiveReport(content);
    else if (id === "tracking") { window.location.href="/theodoi/index.html"; return; }
    else if (id === "notices") await renderNotices(content);
    else if (id === "documents") await renderDocuments(content);
    else if (id === "home-content") await renderHomeContent(content);
    else if (id === "rounds") await renderRounds(content);
    else if (id === "school-plans") await renderSchoolPlans(content);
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
  const style = ["DAT","DA_PHE_DUYET","DA_TIEP_NHAN","DANG_THUC_TAP","DA_DUYET","DA_CONG_BO","DA_DUYET_DIEU_CHINH","DA_KY","DA_DONG_DAU","DA_PHAT_HANH"].includes(status) ? "good"
    : ["TU_CHOI","KHONG_DAT","HUY","TRA_LAI","TRA_LAI_DIEU_CHINH"].includes(status) ? "bad" : "wait";
  const label = ({NHAP:"Nháp",CHO_PHE_DUYET:"Chờ Trưởng khoa duyệt",DA_PHE_DUYET:"Đã duyệt",
    CHO_KY:"Chờ ký",DA_KY:"Đã ký",DA_DONG_DAU:"Đã đóng dấu",DA_PHAT_HANH:"Đã phát hành",THU_HOI:"Đã thu hồi",
    MO_DANG_KY:"Đang mở đăng ký",DONG_DANG_KY:"Đã đóng đăng ký",KET_THUC:"Đã kết thúc",
    TU_CHOI:"Từ chối",HUY:"Đã hủy",DAT:"Đạt",KHONG_DAT:"Không đạt",
    CHO_GOI_DON_VI:"Chờ hỗ trợ đơn vị",CHO_DUYET:"Chờ xác minh và duyệt hồ sơ",CHO_BO_SUNG:"Chờ sinh viên bổ sung",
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

function formatDateText(value) {
  return String(value ?? "").replace(/\b(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2})(?::\d{2})?)?\b/g,
    (_match, year, month, day, hour, minute) => `${day}-${month}-${year}${hour ? ` ${hour}:${minute}` : ""}`);
}

function renderNoticeCards(notices) {
  if (!notices.length) return '<div class="empty">Chưa có thông báo hoặc công văn được đăng.</div>';
  return `<div class="notice-card-list">${notices.map(item => {
    const data = String(item.attachmentDataUrl || "");
    const safeData = /^(data:application\/pdf|data:image\/(?:jpeg|png|webp));base64,[A-Za-z0-9+/]+=*$/.test(data) ? data : "";
    const attachment = safeData ? `<a class="notice-attachment" href="${escapeHtml(safeData)}" download="${escapeHtml(item.attachmentName || "van-ban")}" target="_blank" rel="noopener">Tải tệp đính kèm · ${escapeHtml(item.attachmentName || "Tệp")}</a>` : "";
    return `<article class="notice-card"><div class="notice-card-meta"><span class="notice-category-pill">${escapeHtml(item.category || "THÔNG BÁO")}</span><time>${escapeHtml(formatDateText(item.createdAt || ""))}</time></div><h4>${escapeHtml(item.title)}</h4><p>${escapeHtml(item.content).replace(/\n/g,"<br>")}</p><div class="notice-card-footer"><span>Đăng bởi ${escapeHtml(item.authorName || "Nhà trường")}</span>${attachment}</div></article>`;
  }).join("")}</div>`;
}

const noticePublisherRoles = ["QUAN_TRI","NHAN_VIEN_CTSV","PHO_PHONG_CTSV","NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO"];

async function renderNotices(root) {
  const notices = await api("/api/thong-bao");
  const canPublish = noticePublisherRoles.includes(state.auth?.role);
  root.innerHTML = intro("Thông báo và công văn", "Sinh viên xem các nội dung đã đăng; Phòng Đào tạo, Phòng Công tác sinh viên và quản trị viên có thể đăng nội dung mới.")
    + (canPublish ? `<section class="card notice-composer"><h3>Đăng thông báo hoặc công văn</h3><form id="notice-form" class="form-grid">
      <label>Tiêu đề<input name="title" maxlength="250" required placeholder="Nhập tiêu đề"></label>
      <label>Phân loại<select name="category"><option>THÔNG BÁO</option><option>CÔNG VĂN</option><option>ĐÀO TẠO</option><option>CÔNG TÁC SINH VIÊN</option><option>THỰC TẬP</option></select></label>
      <label class="span-all">Nội dung<textarea name="content" rows="5" maxlength="10000" required placeholder="Nội dung gửi đến sinh viên"></textarea></label>
      <label class="span-all">Tệp đính kèm (PDF, JPG, PNG hoặc WebP · tối đa 3 MB)<input name="attachment" type="file" accept=".pdf,.jpg,.jpeg,.png,.webp,application/pdf,image/jpeg,image/png,image/webp"></label>
      <div class="form-actions"><button type="submit">Đăng ngay</button></div></form></section>` : "")
    + `<section class="notice-feed">${renderNoticeCards(notices)}</section>`;
  const form = root.querySelector("#notice-form");
  form?.addEventListener("submit", async event => {
    event.preventDefault();
    const submit = form.querySelector("button[type=submit]");
    submit.disabled = true;
    try {
      const file = form.elements.namedItem("attachment").files?.[0];
      if (file && file.size > 2_200_000) throw new Error("Tệp quá lớn, vui lòng chọn tệp dưới 2 MB.");
      const attachmentDataUrl = file ? await readFileDataUrl(file) : null;
      await api("/api/thong-bao", {method:"POST", body:{
        title:form.elements.namedItem("title").value.trim(),
        category:form.elements.namedItem("category").value,
        content:form.elements.namedItem("content").value.trim(),
        attachmentName:file?.name || null, attachmentDataUrl
      }});
      notify("Đã đăng thông báo. Sinh viên có thể xem trong trang tổng quan.");
      await renderNotices(root);
    } catch (error) { notify(error.message || "Không thể đăng thông báo.", true); }
    finally { submit.disabled = false; }
  });
}

function readFileDataUrl(file) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result));
    reader.onerror = () => reject(new Error("Không đọc được tệp đính kèm."));
    reader.readAsDataURL(file);
  });
}

function compressSlideFile(file) {
  return new Promise((resolve, reject) => {
    const objectUrl = URL.createObjectURL(file);
    const image = new Image();
    image.onload = () => {
      try {
        const scale = Math.min(1, 1600 / image.width, 1000 / image.height);
        const canvas = document.createElement("canvas");
        canvas.width = Math.max(1, Math.round(image.width * scale));
        canvas.height = Math.max(1, Math.round(image.height * scale));
        canvas.getContext("2d").drawImage(image, 0, 0, canvas.width, canvas.height);
        resolve(canvas.toDataURL("image/jpeg", .82));
      } catch { reject(new Error("Không xử lý được ảnh đã chọn.")); }
      finally { URL.revokeObjectURL(objectUrl); }
    };
    image.onerror = () => { URL.revokeObjectURL(objectUrl); reject(new Error("Tệp đã chọn không phải ảnh hợp lệ.")); };
    image.src = objectUrl;
  });
}

let heroSlides = [];
let heroSlideIndex = 0;
let heroSlideTimer = null;

async function initializeHeroSlider() {
  try {
    heroSlides = await api("/api/public/slides");
    const image = $("#hero-slide-image");
    const artwork = image?.closest(".hero-art");
    if (!Array.isArray(heroSlides) || !heroSlides.length || !image || !artwork) return;
    artwork.classList.add("has-slides");
    image.classList.remove("hidden");
    const showSlide = index => {
      heroSlideIndex = index % heroSlides.length;
      image.src = heroSlides[heroSlideIndex];
      const counter = $("#hero-slide-index");
      if (counter) counter.innerHTML = `${String(heroSlideIndex + 1).padStart(2,"0")} <span>/</span> ${String(heroSlides.length).padStart(2,"0")}`;
    };
    showSlide(0);
    clearInterval(heroSlideTimer);
    if (heroSlides.length > 1) heroSlideTimer = setInterval(() => showSlide(heroSlideIndex + 1), 2000);
  } catch { /* Keep the built-in artwork when the public carousel is unavailable. */ }
}

async function renderHomeContent(root) {
  const slides = await api("/api/public/slides");
  root.innerHTML = intro("Ảnh trang chủ", "Quản trị viên có thể quản lý tối đa 5 ảnh. Ảnh được nén tự động và trình chiếu luân phiên mỗi 2 giây.")
    + `<section class="card"><h3>Ảnh đang hiển thị (${slides.length}/5)</h3>${slides.length ? `<div class="slide-admin-grid">${slides.map((image,index)=>`<figure><img src="${escapeHtml(image)}" alt="Ảnh trang chủ ${index+1}"><figcaption>Ảnh ${index+1}</figcaption></figure>`).join("")}</div>` : '<p class="empty">Chưa có ảnh riêng; trang chủ đang dùng hình minh họa mặc định.</p>'}
      <form id="home-slides-form" class="form-grid"><label class="span-all">Chọn tối đa 5 ảnh mới (JPG, PNG, WebP)<input id="home-slide-files" type="file" accept="image/*" multiple></label><div class="form-actions"><button type="submit">Lưu bộ ảnh</button><button type="button" id="home-slides-clear" class="secondary">Xóa ảnh riêng</button></div></form></section>`;
  const form = root.querySelector("#home-slides-form");
  form.addEventListener("submit", async event => {
    event.preventDefault();
    const files = [...root.querySelector("#home-slide-files").files];
    if (!files.length) { notify("Chọn ảnh trước khi lưu.", true); return; }
    if (files.length > 5) { notify("Chỉ chọn tối đa 5 ảnh.", true); return; }
    if (files.some(file => !file.type.startsWith("image/"))) { notify("Chỉ tải lên tệp hình ảnh.", true); return; }
    const submit = form.querySelector("button[type=submit]");
    submit.disabled = true;
    try {
      const images = await Promise.all(files.map(compressSlideFile));
      await api("/api/public/slides", {method:"PUT", body:{images}});
      await initializeHeroSlider();
      notify("Đã cập nhật ảnh trang chủ.");
      await renderHomeContent(root);
    } catch (error) { notify(error.message || "Không thể lưu ảnh.", true); }
    finally { submit.disabled = false; }
  });
  root.querySelector("#home-slides-clear").addEventListener("click", async event => {
    event.currentTarget.disabled = true;
    try {
      await api("/api/public/slides", {method:"PUT", body:{images:[]}});
      heroSlides = [];
      clearInterval(heroSlideTimer);
      $("#hero-slide-image")?.classList.add("hidden");
      $("#hero-slide-image")?.closest(".hero-art")?.classList.remove("has-slides");
      const counter = $("#hero-slide-index"); if (counter) counter.innerHTML = "01 <span>/</span> 03";
      notify("Đã xóa ảnh riêng, trang chủ dùng lại hình minh họa mặc định.");
      await renderHomeContent(root);
    } catch (error) { notify(error.message || "Không thể xóa ảnh.", true); }
    finally { event.currentTarget.disabled = false; }
  });
}

async function renderDashboard(root) {
  const auth = state.auth || {};
  const items = auth.menu || [];
  const ids = new Set(items.map(item => item.id));
  const data = {};
  const requests = [];
  const load = (key, path) => requests.push(api(path).then(value => { data[key] = value; }).catch(() => { data[key] = null; }));

  if (auth.role === "SINH_VIEN") {
    load("results", "/api/me/ket-qua");
    load("dossiers", "/api/dossiers");
    load("notices", "/api/thong-bao");
  } else {
    if (["assigned", "review", "missing-unit", "intake", "unit-intake", "monitoring", "dossiers"].some(id => ids.has(id))) load("dossiers", "/api/dossiers");
    if (ids.has("students")) load("students", "/api/hoc-vu/sinh-vien");
    if (ids.has("grade-review")) load("pendingGrades", "/api/bang-diem/cho-duyet");
    if (["grade-stats", "course-grades"].some(id => ids.has(id))) load("classes", "/api/lop-hoc-phan");
  }
  await Promise.all(requests);

  const student = auth.role === "SINH_VIEN";
  const results = Array.isArray(data.results) ? data.results : [];
  const graded = results.filter(item => item.score != null && item.attendanceStatus !== "VANG_CO_PHEP");
  const average = graded.length ? (graded.reduce((sum, item) => sum + Number(item.score), 0) / graded.length).toFixed(2) : "—";
  const dossiers = Array.isArray(data.dossiers) ? data.dossiers : [];
  const stats = student ? [
    ["Hồ sơ thực tập", dossiers.length, "Hồ sơ trong tài khoản của bạn"],
    ["Kết quả đã công bố", results.length, "Học phần / đợt có kết quả"],
    ["Điểm trung bình", average, graded.length ? `Tính trên ${graded.length} kết quả có điểm` : "Chưa có điểm được công bố"]
  ] : [
    ...(Array.isArray(data.students) ? [["Sinh viên", data.students.length, "Hồ sơ trong phạm vi được phép xem"]] : []),
    ...(Array.isArray(data.dossiers) ? [["Hồ sơ thực tập", dossiers.length, `${dossiers.filter(item => ["CHO_DUYET", "CHO_TIEP_NHAN", "CHO_GOI_DON_VI"].includes(item.status)).length} hồ sơ đang chờ xử lý`]] : []),
    ...(Array.isArray(data.classes) ? [["Lớp học phần", data.classes.length, "Lớp trong phạm vi tài khoản"]] : []),
    ...(Array.isArray(data.pendingGrades) ? [["Bảng điểm cần xử lý", data.pendingGrades.length, "Chờ duyệt hoặc công bố"]] : [])
  ];
  if (!stats.length) stats.push(["Chức năng được cấp", items.length, "Các mục bên dưới phụ thuộc vai trò của bạn"]);

  root.innerHTML = `<section class="dashboard-welcome"><div><span class="section-eyebrow">KHÔNG GIAN HỌC VỤ SỐ</span><h2>${student ? "Chào mừng bạn trở lại" : "Tổng quan công việc"}, ${escapeHtml(auth.name || "")}</h2><p>${student ? "Theo dõi hồ sơ, kết quả học tập và các dịch vụ sinh viên tại đây." : "Các thống kê dưới đây được tổng hợp trong phạm vi quyền truy cập của tài khoản."}</p></div><span class="dashboard-role">${escapeHtml(roleLabel(auth.role || ""))}</span></section>
    <section class="dashboard-profile"><span class="profile-avatar" aria-hidden="true">${escapeHtml((auth.name || "SV").trim().split(/\s+/).slice(-1)[0].slice(0,1).toUpperCase())}</span><div class="profile-main"><span class="section-eyebrow">${student ? "THÔNG TIN SINH VIÊN" : "TÀI KHOẢN ĐANG ĐĂNG NHẬP"}</span><strong>${escapeHtml(auth.name || "Người dùng")}</strong><small>${escapeHtml(roleLabel(auth.role || ""))} · Mã tài khoản ${escapeHtml(auth.accountId || "—")}</small></div><div class="profile-note"><span class="profile-check">✓</span><span>Phiên đăng nhập đang hoạt động<br><small>Chức năng hiển thị theo vai trò</small></span></div></section>
    <section class="dashboard-stats" aria-label="Thống kê">${stats.map(([label,value,note])=>`<article class="dashboard-stat"><span>${escapeHtml(label)}</span><strong>${escapeHtml(value)}</strong><small>${escapeHtml(note)}</small></article>`).join("")}</section>
    <section class="dashboard-shortcuts"><div class="section-heading"><div><span class="section-eyebrow">TRUY CẬP NHANH</span><h3>Chức năng của bạn</h3><p class="hint">Chọn một mục để tiếp tục công việc.</p></div></div><div class="shortcut-grid">${items.length ? items.map((item,index)=>`<button class="shortcut-card" type="button" data-dashboard-menu="${escapeHtml(item.id)}"><span class="shortcut-number">${String(index+1).padStart(2,"0")}</span><strong>${escapeHtml(item.label)}</strong><span>Mở chức năng <b aria-hidden="true">→</b></span></button>`).join("") : '<p class="empty">Tài khoản chưa được cấp chức năng.</p>'}</div></section>
    ${student ? `<section class="dashboard-notices"><div class="section-heading"><div><span class="section-eyebrow">CẬP NHẬT TỪ NHÀ TRƯỜNG</span><h3>Thông báo và công văn</h3></div></div>${renderNoticeCards(Array.isArray(data.notices) ? data.notices : [])}</section>` : ""}`;
  root.querySelectorAll("[data-dashboard-menu]").forEach(button => button.addEventListener("click", () => openMenu(button.dataset.dashboardMenu)));
}

function actionIcon(label) {
  const text = String(label || "").toLocaleLowerCase("vi");
  if (/duyệt|xác nhận|tiếp nhận|lưu/.test(text)) return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m5 12 4 4L19 6"></path></svg>';
  if (/từ chối|trả lại|ngừng|khóa/.test(text)) return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m7 7 10 10M17 7 7 17"></path><circle cx="12" cy="12" r="9"></circle></svg>';
  if (/gán|bổ sung|phân công/.test(text)) return '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="9" cy="8" r="3"></circle><path d="M3 20v-2a6 6 0 0 1 12 0v2M19 8v6M16 11h6"></path></svg>';
  if (/kích hoạt|mở đăng ký|đóng đăng ký/.test(text)) return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M12 3v9M6.3 6.3a8 8 0 1 0 11.4 0"></path></svg>';
  if (/sửa|cấp quyền/.test(text)) return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="m4 16-.8 4.8L8 20l11.8-11.8a2.1 2.1 0 0 0-3-3zM14.8 6.2l3 3"></path></svg>';
  return '<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="11" cy="11" r="7"></circle><path d="m16 16 4 4M8 11h6"></path></svg>';
}

function closeRecordDetail() {
  if (state.recordClose) state.recordClose();
}

function showRecordDetail(row, headers, actionCell) {
  const host = $("#dialog-host");
  closeRecordDetail();
  const cells = [...row.cells];
  const values = cells.map(cell => formatDateText(cell.innerText.trim()));
  const details = cells.map((cell,index) => ({label:headers[index] || `Thông tin ${index+1}`, value:values[index]}))
    .filter((_item,index) => cellIsActionColumn(cells[index]) === false && values[index]);
  const title = values[0] ? `Chi tiết · ${values[0].split("\n")[0]}` : "Chi tiết thông tin";
  const rowsHtml = details.map(item => `<tr><th scope="row">${escapeHtml(item.label)}</th><td>${escapeHtml(item.value).replace(/\n/g,"<br>")}</td></tr>`).join("");
  host.innerHTML = `<div class="record-backdrop"><section class="record-modal" role="dialog" aria-modal="true" aria-labelledby="record-title"><header class="record-modal-header"><div><span class="section-eyebrow">THÔNG TIN CHI TIẾT</span><h2 id="record-title">${escapeHtml(title)}</h2></div><button type="button" class="icon-button" data-record-close aria-label="Đóng">×</button></header><div class="record-modal-body"><div class="record-detail-table"><table><tbody>${rowsHtml}</tbody></table></div>${row._recordExtraHtml || ""}<section class="record-modal-operation"><span class="section-eyebrow">THAO TÁC</span><div class="record-modal-controls"></div><div class="record-modal-buttons"></div></section></div><footer class="record-modal-footer"><button type="button" class="secondary" data-record-close>Đóng</button></footer></section></div>`;
  const backdrop = host.querySelector(".record-backdrop");
  const closeButtons = host.querySelectorAll("[data-record-close]");
  const finish = () => {
    document.removeEventListener("keydown", onKeyDown);
    host.innerHTML = "";
    state.recordClose = null;
    row.focus?.();
  };
  const onKeyDown = event => { if (event.key === "Escape") finish(); };
  state.recordClose = finish;
  document.addEventListener("keydown", onKeyDown);
  closeButtons.forEach(button => button.addEventListener("click", finish));
  backdrop.addEventListener("click", event => { if (event.target === backdrop) finish(); });

  const controlHost = host.querySelector(".record-modal-controls");
  const buttonHost = host.querySelector(".record-modal-buttons");
  if (actionCell) {
    actionCell.querySelectorAll("select,input").forEach(source => {
      const wrapper = document.createElement("label");
      wrapper.className = "record-modal-control";
      const label = source.matches("[data-advisor-for]") ? "Giảng viên hướng dẫn" : source.matches("[data-org-for]") ? "Đơn vị thực tập" : "Thông tin thao tác";
      wrapper.append(document.createTextNode(label));
      const clone = source.cloneNode(true);
      clone.value = source.value;
      clone.classList.add("record-modal-select");
      clone.addEventListener("change", () => { source.value = clone.value; });
      wrapper.append(clone);
      controlHost.append(wrapper);
    });
    actionCell.querySelectorAll("button").forEach(source => {
      const clone = document.createElement("button");
      clone.type = "button";
      clone.className = String(source.className || "").split(/\s+/).filter(name => name !== "table-icon-button").join(" ");
      clone.textContent = source.dataset.actionLabel || source.getAttribute("aria-label") || source.textContent.trim();
      clone.addEventListener("click", () => { finish(); source.click(); });
      buttonHost.append(clone);
    });
  }
  const hasActions = controlHost.children.length || buttonHost.children.length;
  host.querySelector(".record-modal-operation").classList.toggle("hidden", !hasActions);
  host.querySelector("[data-record-close]")?.focus();
}

function cellIsActionColumn(cell) {
  return Boolean(cell?.querySelector(".row-actions,button,select,input"));
}

function enhanceRecordTables(root) {
  if (!root) return;
  root.querySelectorAll("table").forEach(tableElement => {
    if (tableElement.matches(".grade-entry-table,.grade-config-table")) return;
    const headers = [...tableElement.querySelectorAll("thead th")].map(cell => cell.innerText.trim());
    if (!headers.length) return;
    tableElement.querySelectorAll("tbody tr").forEach(row => {
      if (row.dataset.recordEnhanced === "true") return;
      const cells = [...row.cells];
      if (!cells.length) return;
      cells.forEach(cell => {
        if (!cell.querySelector("button,select,input,textarea")) {
          const formatted = formatDateText(cell.innerText.trim());
          if (formatted !== cell.innerText.trim()) cell.textContent = formatted;
        }
      });
      const actionCell = cells.find(cell => cell.querySelector(".row-actions")) || (cellIsActionColumn(cells.at(-1)) ? cells.at(-1) : null);
      actionCell?.querySelectorAll("select").forEach(select => { select.dataset.recordActionControl = "true"; });
      actionCell?.querySelectorAll("button").forEach(button => {
        if (button.dataset.iconized === "true") return;
        const label = button.dataset.actionLabel || button.textContent.trim();
        button.dataset.actionLabel = label;
        button.title = label;
        button.setAttribute("aria-label", label);
        button.classList.add("table-icon-button");
        button.innerHTML = actionIcon(label);
        button.dataset.iconized = "true";
        if (button.matches("[data-assign-advisor],[data-assign-org]")) {
          button.addEventListener("click", event => {
            const selector = button.dataset.assignAdvisor
              ? actionCell.querySelector(`[data-advisor-for="${button.dataset.assignAdvisor}"]`)
              : actionCell.querySelector(`[data-org-for="${button.dataset.assignOrg}"]`);
            if (!selector?.value) {
              event.preventDefault();
              event.stopImmediatePropagation();
              showRecordDetail(row, headers, actionCell);
            }
          }, true);
        }
      });
      row.dataset.recordEnhanced = "true";
      row.classList.add("record-row");
      row.tabIndex = 0;
      row.setAttribute("aria-label", `Mở chi tiết ${cells[0].innerText.trim() || "bản ghi"}`);
      row.addEventListener("click", event => {
        if (event.target.closest("button,a,input,select,textarea,label")) return;
        showRecordDetail(row, headers, actionCell);
      });
      row.addEventListener("keydown", event => {
        if ((event.key === "Enter" || event.key === " ") && !event.target.closest("button,a,input,select,textarea,label")) {
          event.preventDefault();
          showRecordDetail(row, headers, actionCell);
        }
      });
    });
  });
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
  const canCreate = ["GIAO_VU","QUAN_TRI"].includes(state.auth.role);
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
        <div class="criterion-tools"><div><strong>Tiêu chí và minh chứng</strong><p class="hint">Kết luận tự động đạt khi tất cả tiêu chí đều đạt.</p></div><div class="criterion-preset-tools"><select id="criterion-preset" aria-label="Mẫu tiêu chí"><option value="0">Tín chỉ tích lũy · theo ngưỡng cấu hình theo ngành</option><option value="1">Điểm trung bình tích lũy · theo quy chế đào tạo</option><option value="2">Học phần tiên quyết · theo chương trình đào tạo</option><option value="3">Tình trạng học tập · đang học, không đình chỉ</option><option value="4">Hồ sơ đăng ký · theo checklist của đợt</option></select><button type="button" id="add-criterion-preset" class="secondary">Thêm mẫu đã chọn</button><button type="button" id="add-criterion" class="secondary">Thêm trống</button></div></div>
        <div id="criteria-list" class="criteria-list"></div>
        <p id="eligibility-summary" class="hint" aria-live="polite"></p>
      </div>
      <label class="wide">Lý do kết luận<textarea name="reason" required></textarea></label>
      </div><div class="form-actions"><button type="submit" ${rounds.length ? "" : "disabled"}>Lưu kết quả xét</button></div></form>
      <div class="card"><h3>Kết quả đã ghi nhận</h3><div id="eligibility-table"></div></div>`;

  const criteriaList = root.querySelector("#criteria-list");
  const criterionPresets = [
    {name:"Tín chỉ tích lũy", threshold:"Theo ngưỡng đã cấu hình theo ngành"},
    {name:"Điểm trung bình tích lũy", threshold:"Theo quy chế đào tạo áp dụng"},
    {name:"Học phần tiên quyết", threshold:"Đã hoàn thành theo chương trình đào tạo"},
    {name:"Tình trạng học tập", threshold:"Đang học, không thuộc diện đình chỉ"},
    {name:"Hồ sơ đăng ký", threshold:"Đầy đủ theo checklist của đợt"}
  ];
  const addCriterion = (preset = null) => {
    if (criteriaList.children.length >= 25) { notify("Mỗi lần xét tối đa 25 tiêu chí.", true); return; }
    criteriaList.insertAdjacentHTML("beforeend", `<div class="criterion-item">
      <div class="criterion-header"><strong>Tiêu chí ${criteriaList.children.length + 1}</strong><button type="button" class="secondary" data-remove-criterion>Gỡ</button></div>
      <div class="criterion-grid">
        <label>Tên tiêu chí<input name="name" maxlength="200" required placeholder="Ví dụ: Học phần tiên quyết" value="${escapeHtml(preset?.name || "")}"></label>
        <label>Ngưỡng áp dụng<input name="threshold" maxlength="150" required placeholder="Nhập ngưỡng của ngành / đợt" value="${escapeHtml(preset?.threshold || "")}"></label>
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
    criteriaList.lastElementChild?.querySelector(preset ? '[name="comparedValue"]' : '[name="name"]')?.focus();
  };
  const syncConclusion = () => {
    const outcomes = [...criteriaList.querySelectorAll('[name="passed"]')].map(select => select.value);
    const summary = root.querySelector("#eligibility-summary");
    if (outcomes.some(value => !value)) summary.textContent = "Chọn kết quả cho từng tiêu chí để xác định kết luận.";
    else summary.textContent = `Kết luận dự kiến: ${outcomes.every(value => value === "true") ? "ĐẠT" : "KHÔNG ĐẠT"}.`;
  };
  root.querySelector("#add-criterion").addEventListener("click", () => addCriterion());
  root.querySelector("#add-criterion-preset").addEventListener("click", () => {
    const index = Number(root.querySelector("#criterion-preset").value);
    addCriterion(criterionPresets[index] || null);
  });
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
  const [rounds, organisations,advisors] = await Promise.all([api("/api/rounds"),api("/api/organisations"),api("/api/advisors")]);
  root.innerHTML = intro("Nộp hồ sơ thực tập", "Nếu chưa có đơn vị, gửi hồ sơ sang hàng đợi Trưởng khoa xử lý.")
    + `<form id="registration-form" class="card"><h3>Thông tin đăng ký</h3><div class="form-grid">
      <label>Đợt<select name="roundId" required ${rounds.length ? "" : "disabled"}>${rounds.length ? rounds.map(r=>`<option value="${r.id}">${escapeHtml(r.name)}</option>`).join("") : '<option value="">Không có đợt đang mở đủ điều kiện</option>'}</select></label>
      <label>Đơn vị thực tập<select name="organisationId"><option value="0">Chưa có đơn vị — cần Trưởng khoa hỗ trợ</option>${organisations.map(o=>`<option value="${o.id}">${escapeHtml(o.name)}</option>`).join("")}</select></label>
      <label>Đề nghị giảng viên hướng dẫn<select name="advisorAccountId"><option value="">Nhờ Khoa phân công</option>${advisors.map(a=>`<option value="${a.accountId}">${escapeHtml(a.fullName)}</option>`).join("")}</select></label><label>Vị trí dự kiến<input name="position" required maxlength="200"></label>
      <label class="wide">Mô tả công việc<textarea name="description" maxlength="4000"></textarea></label>
      </div><div class="form-actions"><button ${rounds.length?"":"disabled"}>Nộp hồ sơ</button><button type="button" class="secondary" id="save-registration-draft">Lưu nháp</button></div>${rounds.length ? "" : '<p class="hint">Chỉ đợt đang mở và đã có kết luận đạt mới hiện ở đây.</p>'}</form>`;
  const savedDraft=await api("/api/quy-trinh/nhap");for(const field of $("#registration-form").elements)if(savedDraft.values["draft."+field.name]!=null)field.value=savedDraft.values["draft."+field.name];
  $("#save-registration-draft").onclick=async()=>{try{await api("/api/quy-trinh/nhap",{method:"POST",body:{action:"LUU_NHAP",note:"Sinh viên lưu nháp",data:Object.fromEntries(new FormData($("#registration-form")))}});notify("Đã lưu nháp, chưa nộp hồ sơ.");}catch(e){notify(e.message,true);}};
  $("#registration-form").addEventListener("submit", async event=>{
    event.preventDefault(); const form=Object.fromEntries(new FormData(event.currentTarget));
    try { await api("/api/dossiers", {method:"POST",body:{roundId:Number(form.roundId),organisationId:Number(form.organisationId),position:form.position,description:form.description,advisorAccountId:form.advisorAccountId?Number(form.advisorAccountId):null}}); notify("Đã nộp hồ sơ."); await openMenu("my-dossiers"); }
    catch(error){notify(error.message,true);}
  });
}

async function requestHostDecisionDialog(contacts) {
  const host = $("#dialog-host");
  const managers = contacts.filter(contact => contact.role === "NGUOI_QUAN_LY_THUC_TAP");
  const instructors = contacts.filter(contact => contact.role === "NGUOI_HUONG_DAN");
  return new Promise(resolve => {
    host.innerHTML = `<div class="dialog-backdrop"><section class="dialog-card" role="dialog" aria-modal="true" aria-labelledby="host-decision-title">
      <header class="dialog-header"><div><span class="eyebrow">PHẢN HỒI TIẾP NHẬN</span><h2 id="host-decision-title">Xử lý hồ sơ thực tập</h2></div><button type="button" class="icon-button" data-host-cancel aria-label="Đóng">×</button></header>
      <form id="host-decision-form" class="dialog-body form-grid">
        <label>Người quản lý thực tập<select name="managerAccountId" required><option value="">Chọn người quản lý</option>${managers.map(item => `<option value="${item.accountId}">${escapeHtml(item.fullName)}</option>`).join("")}</select></label>
        <label>Người hướng dẫn tại đơn vị<select name="instructorAccountId" required><option value="">Chọn người hướng dẫn</option>${instructors.map(item => `<option value="${item.accountId}">${escapeHtml(item.fullName)}</option>`).join("")}</select></label>
        <label>Ngày bắt đầu<input name="startDate" type="date" required></label><label>Ngày kết thúc<input name="endDate" type="date" required></label>
        <label class="span-all">Địa điểm thực tập<input name="location" maxlength="500" required></label>
        <label class="span-all">Quy định của đơn vị<textarea name="rules" rows="3" maxlength="4000" required></textarea></label>
        <label class="span-all">Lý do từ chối (nếu không thể tiếp nhận)<textarea name="reason" rows="2" maxlength="4000" placeholder="Nhập lý do nếu chọn từ chối"></textarea></label>
      </form>
      <footer class="dialog-actions"><button type="button" class="secondary" data-host-cancel>Đóng</button>
        <button type="button" class="danger" data-host-refuse>Không tiếp nhận</button><button type="button" data-host-accept>Xác nhận tiếp nhận</button></footer>
    </section></div>`;
    const backdrop = host.querySelector(".dialog-backdrop");
    const form = host.querySelector("#host-decision-form");
    let finished = false;
    const finish = value => {
      if (finished) return;
      finished = true;
      document.removeEventListener("keydown", onKeyDown);
      host.innerHTML = "";
      resolve(value);
    };
    const onKeyDown = event => { if (event.key === "Escape") finish(null); };
    document.addEventListener("keydown", onKeyDown);
    host.querySelectorAll("[data-host-cancel]").forEach(button => button.addEventListener("click", () => finish(null)));
    host.querySelector("[data-host-accept]").addEventListener("click", () => {
      if (!form.reportValidity()) return;
      const fields = Object.fromEntries(new FormData(form));
      if (fields.endDate < fields.startDate) { notify("Ngày kết thúc phải sau hoặc bằng ngày bắt đầu.", true); return; }
      finish({accepted:true, reason:fields.reason.trim(), managerAccountId:Number(fields.managerAccountId),
        instructorAccountId:Number(fields.instructorAccountId), startDate:fields.startDate, endDate:fields.endDate,
        location:fields.location.trim(), rules:fields.rules.trim()});
    });
    host.querySelector("[data-host-refuse]").addEventListener("click", () => {
      const reason = form.elements.reason.value.trim();
      if (!reason) { notify("Nhập lý do trước khi từ chối tiếp nhận.", true); form.elements.reason.focus(); return; }
      finish({accepted:false, reason});
    });
    backdrop.addEventListener("click", event => { if (event.target === backdrop) finish(null); });
    form.elements.managerAccountId.focus();
  });
}

async function requestVerificationDialog(history) {
  const host = $("#dialog-host");
  const entries = history.map(item => `<li><strong>${escapeHtml(item.domain === "DAO_TAO" ? "Phòng Đào tạo" : item.domain === "CTSV" ? "CTSV" : "Sinh viên")}</strong> · ${escapeHtml(item.result)} · ${escapeHtml(item.verifierName)}<br>${escapeHtml(item.reason || item.evidence || "")}</li>`).join("");
  return new Promise(resolve => {
    host.innerHTML = `<div class="dialog-backdrop"><section class="dialog-card" role="dialog" aria-modal="true" aria-labelledby="verify-title">
      <header class="dialog-header"><div><span class="eyebrow">KIỂM TRA HỒ SƠ</span><h2 id="verify-title">Xác minh hồ sơ thực tập</h2></div><button type="button" class="icon-button" data-verify-cancel aria-label="Đóng">×</button></header>
      <div class="dialog-body">${entries ? `<details class="verification-history"><summary>Lịch sử xác minh (${history.length})</summary><ul>${entries}</ul></details>` : ""}
        <form id="verify-form" class="form-grid"><label>Kết luận<select name="result"><option value="DAT">Đạt, chuyển bước tiếp theo</option><option value="CAN_BO_SUNG">Yêu cầu sinh viên bổ sung</option><option value="KHONG_DAT">Không đủ điều kiện</option><option value="CHO_NGOAI_LE">Chờ xử lý ngoại lệ</option></select></label><label>Hạn bổ sung (nếu yêu cầu bổ sung)<input type="date" name="deadline"></label><label>Hạn xử lý cho người nhận (theo quy chế, nếu áp dụng)<input type="date" name="taskDeadline"></label>
        <label class="span-all">Nhận xét / nội dung cần bổ sung<textarea name="reason" rows="3" maxlength="4000" placeholder="Bắt buộc nếu yêu cầu bổ sung"></textarea></label>
        <label class="span-all">Giấy tờ hoặc nội dung đã đối chiếu<textarea name="evidence" rows="3" maxlength="4000" required placeholder="Ghi rõ nguồn thông tin / minh chứng kiểm tra"></textarea></label></form>
      </div><footer class="dialog-actions"><button type="button" class="secondary" data-verify-cancel>Hủy</button><button type="button" data-verify-submit>Ghi nhận xác minh</button></footer>
    </section></div>`;
    bindEvidenceFields(host).catch(e=>notify(e.message,true));
    const backdrop=host.querySelector(".dialog-backdrop"), form=host.querySelector("#verify-form"); let finished=false;
    const finish=value=>{if(finished)return;finished=true;document.removeEventListener("keydown",onKey);host.innerHTML="";resolve(value);};
    const onKey=e=>{if(e.key==="Escape")finish(null);}; document.addEventListener("keydown",onKey);
    host.querySelectorAll("[data-verify-cancel]").forEach(button=>button.addEventListener("click",()=>finish(null)));
    host.querySelector("[data-verify-submit]").addEventListener("click",()=>{
      if(!form.reportValidity())return;const fields=Object.fromEntries(new FormData(form));
      if(fields.result==="CAN_BO_SUNG"&&!fields.reason.trim()){notify("Nhập nội dung sinh viên cần bổ sung.",true);form.elements.reason.focus();return;}
      if(fields.result==="CAN_BO_SUNG"&&!fields.deadline){notify("Chọn hạn bổ sung.",true);return;}
      finish({passed:fields.result==="DAT",result:fields.result,deadline:fields.deadline||null,taskDeadline:fields.taskDeadline||null,reason:fields.reason.trim(),evidence:fields.evidence.trim()});
    });
    backdrop.addEventListener("click",e=>{if(e.target===backdrop)finish(null);});form.elements.result.focus();
  });
}

async function requestSupplementDialog(item, history) {
  const host=$("#dialog-host");
  const requested=history.filter(entry=>entry.domain!=="SINH_VIEN"&&entry.result==="CAN_BO_SUNG")
    .slice(-2).map(entry=>`<li><strong>${escapeHtml(entry.domain==="DAO_TAO"?"Phòng Đào tạo":"CTSV")}</strong>: ${escapeHtml(entry.reason)}</li>`).join("");
  return new Promise(resolve=>{
    host.innerHTML=`<div class="dialog-backdrop"><section class="dialog-card" role="dialog" aria-modal="true" aria-labelledby="supplement-title">
      <header class="dialog-header"><div><span class="eyebrow">SINH VIÊN BỔ SUNG</span><h2 id="supplement-title">Cập nhật hồ sơ thực tập</h2></div><button type="button" class="icon-button" data-supplement-cancel aria-label="Đóng">×</button></header>
      <div class="dialog-body">${requested?`<p>Yêu cầu bổ sung còn hiệu lực:</p><ul>${requested}</ul>`:""}<form id="supplement-form" class="form-grid">
        <label class="span-all">Vị trí thực tập<input name="position" maxlength="200" required value="${escapeHtml(item.position)}"></label>
        <label class="span-all">Mô tả công việc / tài liệu đã cập nhật<textarea name="description" rows="4" maxlength="4000">${escapeHtml(item.description)}</textarea></label>
        <label class="span-all">Nội dung bổ sung<textarea name="evidence" rows="3" maxlength="4000" required placeholder="Nêu giấy tờ hoặc thông tin vừa bổ sung"></textarea></label>
      </form></div><footer class="dialog-actions"><button type="button" class="secondary" data-supplement-cancel>Hủy</button><button type="button" data-supplement-submit>Gửi bổ sung</button></footer>
    </section></div>`;
    const backdrop=host.querySelector(".dialog-backdrop"),form=host.querySelector("#supplement-form");let finished=false;
    const finish=value=>{if(finished)return;finished=true;document.removeEventListener("keydown",onKey);host.innerHTML="";resolve(value);};
    const onKey=e=>{if(e.key==="Escape")finish(null);};document.addEventListener("keydown",onKey);
    host.querySelectorAll("[data-supplement-cancel]").forEach(button=>button.addEventListener("click",()=>finish(null)));
    host.querySelector("[data-supplement-submit]").addEventListener("click",()=>{if(!form.reportValidity())return;finish(Object.fromEntries(new FormData(form)));});
    backdrop.addEventListener("click",e=>{if(e.target===backdrop)finish(null);});form.elements.position.focus();
  });
}

async function requestDocumentDraftDialog(template) {
  const host=$("#dialog-host"), letter=template.type==="GIAY_GIOI_THIEU";
  return new Promise(resolve=>{
    host.innerHTML=`<div class="dialog-backdrop"><section class="dialog-card" role="dialog" aria-modal="true" aria-labelledby="doc-draft-title">
      <header class="dialog-header"><div><span class="eyebrow">TẠO VĂN BẢN</span><h2 id="doc-draft-title">${escapeHtml(template.name)}</h2></div><button type="button" class="icon-button" data-doc-cancel aria-label="Đóng">×</button></header>
      <form id="doc-draft-form" class="dialog-body form-grid"><label class="span-all">Tiêu đề<input name="title" maxlength="200" required value="${escapeHtml(template.title)}"></label>
        <label class="span-all">Mục tiêu<textarea name="objectives" rows="2" maxlength="10000" ${letter?"":"required"}>${escapeHtml(template.objectives)}</textarea></label>
        <label class="span-all">Nội dung<textarea name="content" rows="5" maxlength="20000" required>${escapeHtml(template.content)}</textarea></label>
        <label class="span-all">Kết quả dự kiến<textarea name="expectedResults" rows="2" maxlength="10000" ${letter?"":"required"}>${escapeHtml(template.expectedResults)}</textarea></label>
        <label>Số bản<input name="copies" type="number" min="1" max="100" value="1"></label><label>Phụ lục<input name="appendices" maxlength="2000"></label><label class="span-all">Nơi nhận<input name="recipient" maxlength="200" ${letter?"required":""}></label>
      </form><footer class="dialog-actions"><button type="button" class="secondary" data-doc-cancel>Hủy</button><button type="button" data-doc-save>Tạo phiên bản nháp</button></footer>
    </section></div>`;
    const backdrop=host.querySelector(".dialog-backdrop"),form=host.querySelector("#doc-draft-form");let finished=false;
    const finish=value=>{if(finished)return;finished=true;document.removeEventListener("keydown",onKey);host.innerHTML="";resolve(value);};
    const onKey=e=>{if(e.key==="Escape")finish(null);};document.addEventListener("keydown",onKey);
    host.querySelectorAll("[data-doc-cancel]").forEach(button=>button.addEventListener("click",()=>finish(null)));
    host.querySelector("[data-doc-save]").addEventListener("click",()=>{if(!form.reportValidity())return;finish({type:template.type,...Object.fromEntries(new FormData(form))});});
    backdrop.addEventListener("click",e=>{if(e.target===backdrop)finish(null);});form.elements.title.focus();
  });
}

function documentStatusLabel(status) {
  return ({NHAP:"Bản nháp",CHO_KY:"Chờ ký",DA_KY:"Đã ký",DA_DONG_DAU:"Đã đóng dấu",DA_PHAT_HANH:"Đã phát hành",THU_HOI:"Đã thu hồi"})[status] || status;
}

async function renderDocuments(root) {
  const [dossiers,templates]=await Promise.all([api("/api/van-ban/ho-so"),api("/api/van-ban/templates")]);
  const role=state.auth.role, templateType=role==="SINH_VIEN"?"DE_CUONG":role==="GIAO_VU"?"GIAY_GIOI_THIEU":"";
  root.innerHTML=intro("Văn bản và ký duyệt","Tạo đề cương, trình ký theo đúng vai trò, đóng dấu, phát hành và tra cứu lịch sử từng phiên bản.")+
    `<section class="card"><div class="form-grid"><label class="span-all">Hồ sơ thực tập<select id="documents-dossier">${dossiers.map(item=>`<option value="${item.id}">#${item.id} · ${escapeHtml(item.student)} · ${escapeHtml(item.round)} · ${escapeHtml(item.organisation)}</option>`).join("")}</select></label>
      <div class="form-actions"><button type="button" id="documents-open" ${dossiers.length?"":"disabled"}>Mở văn bản</button>${templateType?`${role==="GIAO_VU"?'<select id="document-type"><option value="GIAY_GIOI_THIEU">Giấy giới thiệu</option><option value="QUYET_DINH">Quyết định</option></select>':""}<button type="button" id="documents-create">Tạo ${templateType==="DE_CUONG"?"đề cương":"giấy giới thiệu"}</button>`:""}</div></div></section>
      <section id="document-workspace"></section>`;
  const picker=root.querySelector("#documents-dossier"), workspace=root.querySelector("#document-workspace");
  async function loadVersions() {
    const dossierId=picker.value;
    if(!dossierId){workspace.innerHTML='<section class="card empty">Chưa có hồ sơ trong phạm vi tài khoản.</section>';return;}
    try {
      const versions=await api(`/api/van-ban/ho-so/${dossierId}`);
      const dossier=dossiers.find(item=>String(item.id)===dossierId);
      workspace.innerHTML=versions.length?versions.map(version=>{
        const canSubmit=version.status==="NHAP"&&((version.type==="DE_CUONG"&&role==="SINH_VIEN")||(["GIAY_GIOI_THIEU","QUYET_DINH"].includes(version.type)&&role==="GIAO_VU"));
        const canSign=version.status==="CHO_KY"&&((["GIAY_GIOI_THIEU","QUYET_DINH"].includes(version.type)&&role==="TRUONG_KHOA")||(version.type==="DE_CUONG"&&["SINH_VIEN","NHAN_VIEN_CTSV","PHO_PHONG_CTSV","GIANG_VIEN_HUONG_DAN","NGUOI_HUONG_DAN"].includes(role)));
        const canStamp=["GIAY_GIOI_THIEU","QUYET_DINH"].includes(version.type)&&version.status==="DA_KY"&&role==="HANH_CHINH";
        const canIssue=["GIAY_GIOI_THIEU","QUYET_DINH"].includes(version.type)&&version.status==="DA_DONG_DAU"&&role==="HANH_CHINH";
        const canReceive=["GIAY_GIOI_THIEU","QUYET_DINH"].includes(version.type)&&version.status==="DA_PHAT_HANH"&&!version.returnedAt&&role==="HANH_CHINH";
        const actions=[canSubmit?`<button data-doc-action="SUBMIT" data-type="${version.type}" data-revision="${version.revision}">Gửi trình ký</button>`:"",
          canSign?`<button data-doc-action="SIGN" data-type="${version.type}" data-revision="${version.revision}">Ký xác nhận</button>`:"",
          canStamp?`<button data-doc-action="CHECK_ADMIN" data-type="${version.type}" data-revision="${version.revision}">Kiểm tra Hành chính</button><button data-doc-action="RETURN" data-type="${version.type}" data-revision="${version.revision}">Trả lại</button><button data-doc-action="STAMP" data-type="${version.type}" data-revision="${version.revision}">Đóng dấu</button>`:"",
          canIssue?`<button data-doc-action="ISSUE" data-type="${version.type}" data-revision="${version.revision}">Phát hành</button>`:"",
          canReceive?`<button data-doc-action="RECEIVE" data-type="${version.type}" data-revision="${version.revision}">Ghi nhận nhận lại</button>`:""].filter(Boolean).join("");
        const signatures=(version.signatures||[]).map(signature=>`<li>${escapeHtml(roleLabel(signature.role))}: ${escapeHtml(signature.name)} · ${escapeHtml(formatDateText(signature.signedAt))}</li>`).join("");
        const history=(version.history||[]).map(event=>`<li>${escapeHtml(event.name)} · ${escapeHtml(event.action)} · ${escapeHtml(formatDateText(event.at))}</li>`).join("");
        return `<article class="card document-version"><header class="section-heading"><div><span class="section-eyebrow">${escapeHtml(version.code)} · v${version.revision}</span><h3>${escapeHtml(version.title)}</h3><p>${escapeHtml(version.type==="DE_CUONG"?"Đề cương thực tập":"Giấy giới thiệu")}</p></div>${statusPill(version.status)}</header>
          <div class="document-copy"><strong>Nội dung</strong><p>${escapeHtml(version.content).replace(/\n/g,"<br>")}</p>${version.objectives?`<p><b>Mục tiêu:</b> ${escapeHtml(version.objectives)}</p>`:""}${version.expectedResults?`<p><b>Kết quả dự kiến:</b> ${escapeHtml(version.expectedResults)}</p>`:""}${version.recipient?`<p><b>Nơi nhận:</b> ${escapeHtml(version.recipient)}</p>`:""}</div>
          <p class="hint">Mã kiểm tra nội dung: <code>${escapeHtml(version.contentHash)}</code></p>
          <details><summary>Chữ ký (${(version.signatures||[]).length})</summary><ul>${signatures||"<li>Chưa có chữ ký</li>"}</ul></details>
          <details><summary>Lịch sử thao tác (${(version.history||[]).length})</summary><ul>${history}</ul></details>
          ${version.issuedAt?`<p>Ngày phát hành: ${escapeHtml(formatDateText(version.issuedAt))}</p>`:""}${version.returnedAt?`<p>Ngày nhận lại: ${escapeHtml(formatDateText(version.returnedAt))}</p>`:""}
          ${actions?`<div class="form-actions">${actions}</div>`:""}</article>`;
      }).join(""):`<section class="card empty">Hồ sơ #${escapeHtml(dossierId)} chưa có phiên bản văn bản. ${dossier?`Trạng thái hồ sơ: ${escapeHtml(statusPill(dossier.status))}`:""}</section>`;
      workspace.querySelectorAll("[data-doc-action]").forEach(button=>button.addEventListener("click",async()=>{
        let detail="";
        if(button.dataset.docAction==="CHECK_ADMIN"){const ok=await confirmDialog("Kiểm tra Hành chính","Xác nhận đủ: đúng thẩm quyền, thể thức, số văn bản, phụ lục, danh sách và hiệu lực phê duyệt.");if(!ok)return;detail="THAM_QUYEN,THE_THUC,SO_VAN_BAN,PHU_LUC,DANH_SACH,HIEU_LUC";}
        if(button.dataset.docAction==="RETURN"){detail=await requestText("Trả văn bản","Ghi rõ nội dung sai hoặc thiếu cần Giáo vụ sửa.","Lý do");if(!detail)return;}
        if(button.dataset.docAction==="RECEIVE") {detail=await requestDate("Ghi nhận ngày nhận lại","Chọn ngày nhận lại văn bản.","Ngày nhận lại");if(!detail)return;}
        try {await api(`/api/van-ban/ho-so/${dossierId}/thao-tac`,{method:"POST",body:{type:button.dataset.type,revision:Number(button.dataset.revision),action:button.dataset.docAction,detail}});notify("Đã cập nhật trạng thái văn bản.");await loadVersions();}
        catch(error){notify(error.message,true);}
      }));
    } catch(error) { workspace.innerHTML=`<section class="card empty">${escapeHtml(error.message)}</section>`; }
  }
  root.querySelector("#documents-open")?.addEventListener("click",loadVersions);
  picker.addEventListener("change",loadVersions);
  root.querySelector("#documents-create")?.addEventListener("click",async()=>{
    const template=templates.find(item=>item.type===(root.querySelector("#document-type")?.value||templateType));if(!template){notify("Không tìm thấy mẫu văn bản.",true);return;}
    const draft=await requestDocumentDraftDialog(template);if(!draft)return;
    try{await api(`/api/van-ban/ho-so/${picker.value}`,{method:"POST",body:draft});notify("Đã tạo phiên bản văn bản nháp.");await loadVersions();}
    catch(error){notify(error.message,true);}
  });
  if(dossiers.length) await loadVersions();
  else workspace.innerHTML='<section class="card empty">Chưa có hồ sơ trong phạm vi tài khoản.</section>';
}

async function renderDossiers(root, menuId) {
  const canAssign = ["NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","TRUONG_KHOA","QUAN_TRI"].includes(state.auth.role);
  const canReceive = state.auth.role === "GIAO_VU";
  const canFacultyReview = state.auth.role === "PHO_KHOA";
  const canUnitDecision = ["DON_VI_THUC_TAP","NGUOI_TIEP_NHAN","NGUOI_QUAN_LY_THUC_TAP"].includes(state.auth.role);
  const canVerifyDossier = ["NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","NHAN_VIEN_CTSV","PHO_PHONG_CTSV"].includes(state.auth.role);
  const canSupplementDossier = state.auth.role === "SINH_VIEN";
  let advisors=[], organisations=[];
  if (canAssign) [advisors,organisations]=await Promise.all([api("/api/advisors"),api("/api/organisations")]);
  const path = menuId === "monitoring" ? "/api/monitoring/intake" : "/api/dossiers";
  const dossiers = await api(path);
  const processes = new Map((await api("/api/quy-trinh/ho-so")).map(c=>[c.dossier.id,c.process.values.stage]));
  const filterStatus = menuId === "unit-intake" ? "DA_TIEP_NHAN" : menuId === "missing-unit" ? "CHO_GOI_DON_VI" : menuId === "review" ? "CHO_DUYET" : null;
  const visible = filterStatus ? dossiers.filter(item=>item.status===filterStatus) : dossiers;
  const introText = menuId === "missing-unit" ? "Hồ sơ chưa có đơn vị được chuyển vào hàng đợi để Trưởng khoa / Phòng Đào tạo hỗ trợ."
    : menuId === "intake" ? "Theo dõi hồ sơ tiếp nhận, gán GVHD và bổ sung đơn vị còn thiếu."
    : menuId === "unit-intake" ? "Đơn vị xác nhận nhận sinh viên, phân công người quản lý và người hướng dẫn, đồng thời xác nhận thời gian, địa điểm và quy định thực tập."
    : menuId === "review" ? (canFacultyReview ? "Phó khoa rà soát chuyên môn trước; Trưởng khoa chỉ ra quyết định sau bước này." : "Hồ sơ chờ quyết định của Trưởng khoa sau khi Phó khoa rà soát.")
    : "Xem trạng thái hồ sơ trong phạm vi quyền của tài khoản.";
  root.innerHTML = intro(titles[menuId] || "Hồ sơ", introText) + `<div class="card"><div id="dossier-table"></div></div>`;
  const rows = visible.map(item=>{
    const actions=[];
    const phase=processes.get(item.id);
    if (canAssign && ["GIAO_VU_VONG_1","CHO_XAC_MINH","GIAO_VU_VONG_2"].includes(phase)) {
      actions.push(`<select data-advisor-for="${item.id}"><option value="">Chọn GVHD</option>${advisors.map(a=>`<option value="${a.accountId}" ${a.accountId===item.advisorAccountId?"selected":""}>${escapeHtml(a.fullName)}</option>`).join("")}</select><button data-assign-advisor="${item.id}">Gán GVHD</button>`);
      if (item.status === "CHO_GOI_DON_VI") actions.push(`<select data-org-for="${item.id}"><option value="">Chọn đơn vị</option>${organisations.map(o=>`<option value="${o.id}">${escapeHtml(o.name)}</option>`).join("")}</select><button data-assign-org="${item.id}">Bổ sung đơn vị</button>`);
    }
    if (canReceive && phase === "DA_PHAT_HANH") actions.push(`<button data-receive="${item.id}">Xác nhận tiếp nhận</button>`);
    if (canUnitDecision && menuId === "unit-intake" && item.status === "DA_TIEP_NHAN") actions.push(`<button data-unit-decision="${item.id}">Phản hồi đơn vị</button>`);
    if (canVerifyDossier && phase === "CHO_XAC_MINH") actions.push(`<button data-verify-dossier="${item.id}">Xác minh ${state.auth.role.includes("CTSV") ? "CTSV" : "PĐT"}</button>`);
    if (canSupplementDossier && item.status === "CHO_BO_SUNG") actions.push(`<button data-supplement-dossier="${item.id}">Bổ sung hồ sơ</button>`);
    if (canFacultyReview && phase === "CHO_PHO_KHOA") actions.push(`<button data-faculty-review="${item.id}">Rà soát chuyên môn</button>`);
    if (state.auth.role === "TRUONG_KHOA" && phase === "CHO_TRUONG_KHOA") actions.push(`<button data-decision="${item.id}" data-approve="true">Duyệt</button><button class="danger" data-decision="${item.id}" data-approve="false">Từ chối</button>`);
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
  root.querySelectorAll("[data-unit-decision]").forEach(button=>button.addEventListener("click",async()=>{
    try {
      const contacts=await api(`/api/dossiers/${button.dataset.unitDecision}/unit-contacts`);
      const decision=await requestHostDecisionDialog(contacts);
      if(!decision) return;
      await api(`/api/dossiers/${button.dataset.unitDecision}/unit-decision`,{method:"POST",body:decision});
      notify(decision.accepted?"Đã xác nhận tiếp nhận và phân công người phụ trách.":"Đã trả hồ sơ về Khoa kèm lý do từ chối.");
      await openMenu(menuId);
    } catch(error) { notify(error.message,true); }
  }));
  root.querySelectorAll("[data-verify-dossier]").forEach(button=>button.addEventListener("click",async()=>{
    try {
      const history=await api(`/api/dossiers/${button.dataset.verifyDossier}/verifications`);
      const verification=await requestVerificationDialog(history);
      if(!verification)return;
      await api(`/api/dossiers/${button.dataset.verifyDossier}/verification`,{method:"POST",body:verification});
      notify(verification.passed?"Đã ghi nhận xác minh đạt.":"Đã gửi yêu cầu bổ sung cho sinh viên.");
      await openMenu(menuId);
    } catch(error) { notify(error.message,true); }
  }));
  root.querySelectorAll("[data-supplement-dossier]").forEach(button=>button.addEventListener("click",async()=>{
    try {
      const item=visible.find(row=>String(row.id)===button.dataset.supplementDossier);
      const history=await api(`/api/dossiers/${button.dataset.supplementDossier}/verifications`);
      const supplement=await requestSupplementDialog(item,history);
      if(!supplement)return;
      await api(`/api/dossiers/${button.dataset.supplementDossier}/supplement`,{method:"PUT",body:supplement});
      notify("Đã gửi lại hồ sơ bổ sung.");await openMenu(menuId);
    } catch(error) { notify(error.message,true); }
  }));
  root.querySelectorAll("[data-faculty-review]").forEach(button=>button.addEventListener("click",async()=>{
    const comment=await requestText("Rà soát chuyên môn", "Nhập nhận xét về đơn vị, vị trí, thời gian và điều kiện thực tập.", "Ý kiến rà soát");
    if(!comment) return;
    try{await api(`/api/dossiers/${button.dataset.facultyReview}/faculty-review`,{method:"POST",body:{comment}});notify("Đã ghi nhận bước Phó khoa rà soát.");await openMenu(menuId);}catch(error){notify(error.message,true);}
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
  const reviewItems=pending.map(sheet=>{
    const c=classById.get(sheet.classId),status=sheet.status;
    const waiting=status==="CHO_DUYET"||status==="CHO_DUYET_DIEU_CHINH";
    const approved=status==="DA_DUYET"||status==="DA_DUYET_DIEU_CHINH";
    const isAdjustment=status.endsWith("DIEU_CHINH");
    const gradeRows=sheet.rows.map(r=>{
      const components=sheet.components.map((component,index)=>`${escapeHtml(component.name)}: ${r.scores[index]==null?"—":Number(r.scores[index]).toFixed(2)}`).join(" · ");
      return `<tr><td>${escapeHtml(r.studentCode)}</td><td>${escapeHtml(r.fullName)}</td><td>${escapeHtml(components||"—")}</td><td>${escapeHtml(displayedTotal(r))}</td><td>${r.attendanceStatus==="VANG_CO_PHEP"?escapeHtml(r.absenceReason):escapeHtml(r.comments||"—")}</td></tr>`;
    });
    const label=isAdjustment?"Bản điều chỉnh":"Bảng điểm";
    const actions=[];
    if(waiting)actions.push(`<button data-grade-action="approve" data-id="${sheet.classId}" data-revision="${sheet.revision}">Duyệt</button><button class="danger" data-grade-action="return" data-id="${sheet.classId}" data-revision="${sheet.revision}">Trả lại</button>`);
    if(approved)actions.push(`<button data-grade-action="publish" data-id="${sheet.classId}" data-revision="${sheet.revision}">Công bố phiên bản ${sheet.revision}</button>`);
    actions.push(`<button class="secondary" data-grade-history="${sheet.classId}">Lịch sử phiên bản</button>`);
    const extra=`<div class="record-extra-detail">${sheet.adjustmentReason?`<div class="notice-banner"><strong>Lý do đề nghị:</strong> ${escapeHtml(sheet.adjustmentReason)}${sheet.publishedSnapshot?`<br><strong>Điểm đang công bố:</strong> Phiên ${sheet.publishedSnapshot.revision} · ${escapeHtml(sheet.publishedSnapshot.publishedAt||"")}`:""}</div>`:""}${sheet.reviewComment?`<div class="notice-banner review-note"><strong>Phản hồi:</strong> ${escapeHtml(sheet.reviewComment)}</div>`:""}<h3>Danh sách điểm sinh viên</h3>${table(["Mã SV","Sinh viên","Điểm thành phần","Điểm tổng","Nhận xét / lý do vắng"],gradeRows)}</div>`;
    return {sheet,extra,rowHtml:`<tr data-review-sheet="${sheet.classId}-${sheet.revision}"><td><strong>${escapeHtml(c?.code||`Lớp ${sheet.classId}`)}</strong><small class="sub-cell">${escapeHtml(c?.course.name||"")}</small></td><td>${label}</td><td>Phiên ${sheet.revision}</td><td>${sheet.rows.length}</td><td>${statusPill(status)}</td><td><div class="row-actions">${actions.join("")}</div></td></tr>`};
  });
  list.innerHTML=`<div class="card"><h3>Hàng chờ xử lý</h3>${table(["Lớp học phần","Loại hồ sơ","Phiên bản","Sinh viên","Trạng thái","Thao tác"],reviewItems.map(item=>item.rowHtml))}</div>`;
  reviewItems.forEach(({sheet,extra})=>{
    const row=list.querySelector(`[data-review-sheet="${sheet.classId}-${sheet.revision}"]`);
    if(row) row._recordExtraHtml=extra;
  });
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
  const [classes,semesters]=await Promise.all([api("/api/lop-hoc-phan"),api("/api/hoc-ky")]);
  root.innerHTML=intro("Thống kê điểm","Số sinh viên có/chưa có điểm phản ánh đúng danh sách lớp. Tỷ lệ đạt chỉ hiện khi nhập ngưỡng đạt.")
    +`<div class="card"><h3>Theo lớp học phần</h3><div class="form-grid"><label>Lớp học phần<select id="stats-class">${classes.map(c=>`<option value="${c.id}">${escapeHtml(c.code)} · ${escapeHtml(c.course.name)}</option>`).join("")}</select></label><label>Ngưỡng đạt (0–10, tùy chọn)<input id="stats-threshold" type="number" min="0" max="10" step="0.01" placeholder="Ví dụ: 5"></label><div class="form-actions"><button id="stats-load">Xem thống kê lớp</button></div></div><div id="stats-result"></div></div>
    <div class="card"><h3>Tổng hợp theo học kỳ</h3><p class="hint">Gộp các lớp trong học kỳ đã chọn; tỷ lệ đạt dùng ngưỡng theo quy chế.</p><div class="form-grid"><label>Học kỳ<select id="stats-semester">${semesters.map(s=>`<option value="${s.id}">${escapeHtml(s.name)} · ${escapeHtml(s.schoolYear)}</option>`).join("")}</select></label><label>Ngưỡng đạt (0–10, tùy chọn)<input id="semester-threshold" type="number" min="0" max="10" step="0.01" placeholder="Ví dụ: 5"></label><div class="form-actions"><button id="semester-stats-load">Xem tổng hợp học kỳ</button></div></div><div id="semester-stats-result"></div></div>`;
  if(!classes.length){root.querySelector("#stats-result").innerHTML='<p class="hint">Chưa có lớp học phần để thống kê riêng.</p>';root.querySelector("#stats-load").disabled=true;}
  if(!semesters.length){root.querySelector("#semester-stats-result").innerHTML='<p class="hint">Chưa có học kỳ để tổng hợp.</p>';root.querySelector("#semester-stats-load").disabled=true;}
  root.querySelector("#stats-load").addEventListener("click",async()=>{const classId=Number(root.querySelector("#stats-class").value),threshold=root.querySelector("#stats-threshold").value;try{const data=await api(`/api/bang-diem/${classId}/thong-ke${threshold===""?"":`?nguongDat=${encodeURIComponent(threshold)}`}`);root.querySelector("#stats-result").innerHTML=`<div class="stats-grid"><div class="stat-card"><span>Tổng sinh viên</span><strong>${data.totalStudents}</strong></div><div class="stat-card"><span>Đã có điểm</span><strong>${data.withGrade}</strong></div><div class="stat-card"><span>Chưa nhập đủ</span><strong>${data.withoutGrade}</strong></div><div class="stat-card"><span>Vắng có lý do</span><strong>${data.excusedAbsent}</strong></div><div class="stat-card"><span>Đạt theo ngưỡng</span><strong>${threshold===""?"—":data.passed}</strong></div><div class="stat-card"><span>Tỷ lệ đạt</span><strong>${data.passRate==null?"—":`${Number(data.passRate).toFixed(2)}%`}</strong></div></div><p class="hint stats-note">${threshold===""?"Chưa áp dụng ngưỡng đạt; nhập ngưỡng theo quy chế đã thống nhất để tính tỷ lệ.":`Tính trên ${data.withGrade} sinh viên có điểm, với ngưỡng ${Number(data.passingThreshold).toFixed(2)} / 10.`}</p>`;}catch(error){notify(error.message,true);}});
  root.querySelector("#semester-stats-load").addEventListener("click",async()=>{const semesterId=Number(root.querySelector("#stats-semester").value),threshold=root.querySelector("#semester-threshold").value;try{const data=await api(`/api/bang-diem/thong-ke-hoc-ky?semesterId=${semesterId}${threshold===""?"":`&nguongDat=${encodeURIComponent(threshold)}`}`),names=new Map(classes.map(c=>[c.id,`${c.code} · ${c.course.name}`]));const pct=data.passRate==null?"—":`${Number(data.passRate).toFixed(2)}%`;root.querySelector("#semester-stats-result").innerHTML=`<div class="stats-grid"><div class="stat-card"><span>Sinh viên trong danh sách lớp</span><strong>${data.totalStudents}</strong></div><div class="stat-card"><span>Đã có điểm</span><strong>${data.withGrade}</strong></div><div class="stat-card"><span>Chưa nhập đủ</span><strong>${data.withoutGrade}</strong></div><div class="stat-card"><span>Vắng có lý do</span><strong>${data.excusedAbsent}</strong></div><div class="stat-card"><span>Đạt theo ngưỡng</span><strong>${threshold===""?"—":data.passed}</strong></div><div class="stat-card"><span>Tỷ lệ đạt</span><strong>${pct}</strong></div></div>${table(["Lớp học phần","Tổng SV","Có điểm","Chưa đủ","Vắng phép","Đạt","Tỷ lệ"],data.classes.map(s=>`<tr><td>${escapeHtml(names.get(s.classId)||`Lớp #${s.classId}`)}</td><td>${s.totalStudents}</td><td>${s.withGrade}</td><td>${s.withoutGrade}</td><td>${s.excusedAbsent}</td><td>${threshold===""?"—":s.passed}</td><td>${threshold===""||s.passRate==null?"—":`${Number(s.passRate).toFixed(2)}%`}</td></tr>`))}<p class="hint stats-note">${threshold===""?"Chưa áp dụng ngưỡng đạt; tỷ lệ không được tính.":`Tỷ lệ đạt tính trên ${data.withGrade} sinh viên có kết quả với ngưỡng ${Number(data.passingThreshold).toFixed(2)} / 10.`}</p>`;}catch(error){notify(error.message,true);}});
}

$("#toggle-password").addEventListener("click",()=>{
  const input=$("#password"); const show=input.type==="password"; input.type=show?"text":"password"; $("#toggle-password").textContent=show?"Ẩn":"Hiện";
});
document.addEventListener("click", event => {
  if (event.target.closest("[data-open-login]")) showLogin();
});
$("#back-home").addEventListener("click", showHome);
const lookupModal = $("#public-lookup-modal");
const lookupForm = $("#public-lookup-form");
const lookupResult = $("#public-lookup-result");
let lookupReturnFocus = null;

function openPublicLookup() {
  if (!lookupModal) return;
  lookupReturnFocus = document.activeElement;
  lookupModal.classList.remove("hidden");
  document.body.classList.add("lookup-open");
  lookupResult?.classList.add("hidden");
  $("#public-lookup-mssv")?.focus();
}

function closePublicLookup() {
  if (!lookupModal || lookupModal.classList.contains("hidden")) return;
  lookupModal.classList.add("hidden");
  document.body.classList.remove("lookup-open");
  lookupResult?.classList.add("hidden");
  lookupReturnFocus?.focus?.();
}

const lookupOpenButton = $("#public-lookup-open");
const lookupCloseButton = $("#public-lookup-close");
lookupOpenButton?.addEventListener("click", openPublicLookup);
lookupCloseButton?.addEventListener("click", closePublicLookup);
lookupModal?.addEventListener("click", event => {
  if (event.target === lookupModal) closePublicLookup();
});
document.addEventListener("keydown", event => {
  if (event.key === "Escape" && lookupModal && !lookupModal.classList.contains("hidden")) closePublicLookup();
});

const publicDossierStatus = status => ({
  CHO_GOI_DON_VI: "Đang chờ bổ sung đơn vị thực tập",
  CHO_DUYET: "Đang chờ Trưởng khoa xét duyệt",
  CHO_TIEP_NHAN: "Đã được duyệt, đang chờ Phòng Đào tạo tiếp nhận",
  DA_TIEP_NHAN: "Đã duyệt và được Phòng Đào tạo tiếp nhận",
  TU_CHOI: "Hồ sơ chưa được duyệt",
  HUY: "Hồ sơ đã được hủy"
})[status] || "Hồ sơ đang được xử lý";

lookupForm?.addEventListener("submit", async event => {
  event.preventDefault();
  const input = $("#public-lookup-mssv");
  const button = $("#public-lookup-submit");
  const mssv = input.value.trim().toUpperCase();
  const oldLabel = button.textContent;
  button.disabled = true;
  button.textContent = "Đang tra cứu…";
  lookupResult.classList.remove("hidden");
  lookupResult.innerHTML = '<div class="lookup-result-card"><span class="lookup-result-state"><i></i>Đang kiểm tra hồ sơ…</span></div>';
  try {
    const result = await api(`/api/tra-cuu/ho-so?mssv=${encodeURIComponent(mssv)}`);
    if (!result.found) {
      lookupResult.innerHTML = '<div class="lookup-not-found"><strong>Chưa tìm thấy hồ sơ.</strong><br>Vui lòng kiểm tra lại MSSV hoặc liên hệ Phòng Đào tạo để được hỗ trợ.</div>';
      return;
    }
    const approved = ["CHO_TIEP_NHAN", "DA_TIEP_NHAN"].includes(result.status);
    lookupResult.innerHTML = `<div class="lookup-result-card ${approved ? "is-approved" : "is-pending"}">
      <div class="lookup-result-state"><i></i>${escapeHtml(publicDossierStatus(result.status))}</div>
      <dl class="lookup-result-data"><dt>Mã số sinh viên</dt><dd>${escapeHtml(mssv)}</dd>
      <dt>Đợt thực tập</dt><dd>${escapeHtml(result.roundName || "—")}</dd>
      <dt>Ngày nộp hồ sơ</dt><dd>${escapeHtml(formatDateText(result.submittedAt || "—"))}</dd></dl>
    </div>`;
  } catch (error) {
    lookupResult.innerHTML = `<div class="lookup-not-found">${escapeHtml(error.message || "Không thể tra cứu lúc này. Vui lòng thử lại.")}</div>`;
  } finally {
    button.disabled = false;
    button.textContent = oldLabel;
  }
});

const scrollToTopButton = $("#scroll-to-top");
const syncScrollToTop = () => scrollToTopButton?.classList.toggle("hidden", window.scrollY < 320);
window.addEventListener("scroll", syncScrollToTop, {passive:true});
scrollToTopButton?.addEventListener("click", () => window.scrollTo({top:0, behavior:"smooth"}));
syncScrollToTop();

$("#public-menu-toggle")?.addEventListener("click", event => {
  const expanded = event.currentTarget.getAttribute("aria-expanded") === "true";
  event.currentTarget.setAttribute("aria-expanded", String(!expanded));
  $(".public-nav").classList.toggle("is-open", !expanded);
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
  initializeHeroSlider();
  const token=sessionStorage.getItem("internship-token");
  if(!token){showHome();return;}
  state.auth={token};
  try{showApp(await api("/api/auth/me"));}catch{signOut(false);}
})();

const recordTableObserver = new MutationObserver(() => enhanceRecordTables($("#content")));
recordTableObserver.observe($("#content"), {childList:true,subtree:true});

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
