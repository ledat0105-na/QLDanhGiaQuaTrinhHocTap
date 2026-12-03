Object.assign(flowLabels,{
  CHO_PHE_DUYET_PHONG:"Chờ Phó phòng duyệt",CHO_PHO_PHONG_DAO_TAO:"Chờ Phó phòng Đào tạo",CHO_PHO_PHONG_CTSV:"Chờ Phó phòng CTSV",
  CHO_PHO_KHOA_DIEU_CHINH:"Chờ thẩm định điều chỉnh",CHO_TRUONG_KHOA_DIEU_CHINH:"Chờ duyệt điều chỉnh",CHO_DON_VI_XAC_NHAN:"Chờ đại diện đơn vị xác nhận",
  TAM_DUNG:"Đã tạm dừng",DA_DUNG:"Đã dừng hồ sơ",VAN_BAN_TRA_LAI:"Văn bản cần sửa",CHO_TIM_DON_VI:"Đang gia hạn tìm đơn vị",
  DE_NGHI_DIEU_CHINH:"Gửi đề nghị điều chỉnh / sự cố",THAM_DINH_DIEU_CHINH:"Phó khoa thẩm định",PHE_DUYET_DIEU_CHINH:"Trưởng khoa quyết định",
  TU_CHOI_DIEU_CHINH:"Trả lại đề nghị",GIOI_THIEU_DON_VI:"Giới thiệu đơn vị khác",GIA_HAN_TIM_DON_VI:"Gia hạn tìm đơn vị",DUNG_HO_SO:"Dừng hồ sơ",
  TONG_HOP_DON_VI:"Quản lý tổng hợp đánh giá",TRA_LAI_TONG_HOP:"Trả người quản lý bổ sung",DON_VI_XAC_NHAN:"Đại diện đơn vị xác nhận hoàn thành",CHI_DAO_BGH:"Chỉ đạo xử lý",
  DOI_DON_VI:"Đổi đơn vị",DOI_PHU_TRACH:"Đổi quản lý / người hướng dẫn",GIA_HAN:"Kéo dài thời gian",TIEP_TUC:"Tiếp tục thực tập",BIEN_BAN:"Lập biên bản vi phạm",
  CAU_HINH_KE_HOACH:"Cấu hình phê duyệt cấp trường",THAM_DINH_KE_HOACH:"Phó khoa rà soát kế hoạch",TRINH_BGH:"Trình BGH",BGH_PHE_DUYET:"BGH phê duyệt",BGH_TRA_LAI:"BGH trả lại",KHAC_PHUC_KE_HOACH:"Nộp khắc phục kế hoạch",
  GUI_DUYET_DOT:"Gửi Trưởng khoa duyệt",PHE_DUYET_DOT:"Trưởng khoa duyệt kế hoạch",MO_DANG_KY:"Mở đăng ký"
});
async function evidenceOptions(resource,id) {return api(`/api/minh-chung/${resource}/${id}`);}
async function bindEvidenceFields(host,context=state.evidenceResource) {
  if(!context)return;
  const assets=await evidenceOptions(context.resource,context.id);
  host.querySelectorAll('[name="evidence"]').forEach(field=>{
    const selected=field.value,select=document.createElement("select");select.name="evidence";select.required=field.required;
    select.innerHTML='<option value="">Chọn minh chứng đã tải lên</option>'+assets.map(a=>`<option value="asset:${a.id}">${escapeHtml(a.filename)} · bản ${a.version} · ${escapeHtml(a.category)}</option>`).join("");
    select.value=selected;field.replaceWith(select);
  });
}
async function renderEvidenceBox(host,resource,id,locked=false) {
  const box=document.createElement("section");box.className="card";host.append(box);
  const assets=await evidenceOptions(resource,id),readonly=["BAN_GIAM_HIEU","HANH_CHINH","PHO_KHOA","TRUONG_KHOA"].includes(state.auth.role);
  box.innerHTML=`<h3>Tệp minh chứng và phiên bản</h3>${!readonly&&!locked?`<form class="form-grid" data-upload><label>Loại minh chứng<select name="category">${["HOC_VU","CTSV","BAO_CAO","XAC_NHAN_DON_VI","BIEN_BAN","PHU_LUC","SAN_PHAM"].map(c=>`<option>${c}</option>`).join("")}</select></label><label>Tệp (tối đa 20 MB)<input name="file" type="file" required></label><div><button>Tải và lưu phiên bản</button></div></form>`:""}${locked?'<p>Hồ sơ đã được tổng hợp/xác nhận. Cần trả lại trước khi thay đổi minh chứng.</p>':""}<p>Chuẩn bị báo cáo và giấy xác nhận trước khi người quản lý tổng hợp đánh giá.</p>${table(["Tên tệp","Phiên bản","Loại","Thời điểm","Tải xuống"],assets.map(a=>`<tr><td>${escapeHtml(a.filename)}</td><td>${a.version}</td><td>${escapeHtml(a.category)}</td><td>${escapeHtml(a.at)}</td><td><button type="button" data-file="${a.id}">Tải xuống</button></td></tr>`))}`;
  box.querySelector("[data-upload]")?.addEventListener("submit",async e=>{
    e.preventDefault();const button=e.currentTarget.querySelector("button");button.disabled=true;
    try{const response=await fetch(`/api/minh-chung/${resource}/${id}`,{method:"POST",headers:{Authorization:`Bearer ${state.auth.token}`},body:new FormData(e.currentTarget)});const result=await response.json();if(!response.ok)throw new Error(result.message||"Không tải được tệp");notify("Đã lưu tệp và phiên bản.");const parent=box.parentElement;box.remove();await renderEvidenceBox(parent,resource,id,locked);}
    catch(error){notify(error.message,true);button.disabled=false;}
  });
  box.querySelectorAll("[data-file]").forEach(b=>b.onclick=async()=>{
    try{const response=await fetch(`/api/minh-chung/${resource}/${id}/${b.dataset.file}`,{headers:{Authorization:`Bearer ${state.auth.token}`}});if(!response.ok)throw new Error("Không có quyền hoặc tệp không hợp lệ.");const url=URL.createObjectURL(await response.blob()),a=document.createElement("a");a.href=url;a.download=assets.find(x=>x.id===b.dataset.file).filename;a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);}
    catch(error){notify(error.message,true);}
  });
}
async function renderDossierExtras(host,item) {
  const d=item.dossier,p=item.process.values,role=state.auth.role,actions=[];
  state.evidenceResource={resource:"ho-so",id:d.id};await renderEvidenceBox(host,"ho-so",d.id,!!p.confirmation||!!p.managerSummary);
  if(!["DA_CONG_NHAN","DA_DUNG"].includes(p.stage)){
    if(["SINH_VIEN","GIAO_VU","NGUOI_QUAN_LY_THUC_TAP","NGUOI_HUONG_DAN","GIANG_VIEN_HUONG_DAN"].includes(role)&&p.pendingRequest!=="true")actions.push("DE_NGHI_DIEU_CHINH");
    if(role==="PHO_KHOA"&&p.stage==="CHO_PHO_KHOA_DIEU_CHINH")actions.push("THAM_DINH_DIEU_CHINH","TU_CHOI_DIEU_CHINH");
    if(role==="TRUONG_KHOA"&&p.stage==="CHO_TRUONG_KHOA_DIEU_CHINH")actions.push("PHE_DUYET_DIEU_CHINH","TU_CHOI_DIEU_CHINH");
    if(role==="TRUONG_KHOA"&&d.status==="CHO_GOI_DON_VI")actions.push("GIOI_THIEU_DON_VI","GIA_HAN_TIM_DON_VI","DUNG_HO_SO");
    if(role==="NGUOI_QUAN_LY_THUC_TAP"&&p.stage==="DANG_THUC_TAP")actions.push("TONG_HOP_DON_VI");
    if(role==="DON_VI_THUC_TAP"&&p.stage==="CHO_DON_VI_XAC_NHAN")actions.push("DON_VI_XAC_NHAN","TRA_LAI_TONG_HOP");
    if(role==="BAN_GIAM_HIEU")actions.push("CHI_DAO_BGH");
  }
  if(!actions.length)return;
  const panel=document.createElement("section");panel.className="card";host.append(panel);
  panel.innerHTML=`<h3>Điều chỉnh, tổng hợp và chỉ đạo</h3><div class="row-actions">${actions.map(a=>`<button data-extra="${a}">${escapeHtml(flowText(a))}</button>`).join("")}</div><div data-extra-form></div>`;
  panel.querySelectorAll("[data-extra]").forEach(button=>button.onclick=async()=>{
    const action=button.dataset.extra,formHost=panel.querySelector("[data-extra-form]");
    renderProcessForm(formHost,action,[],async body=>{
      body.data={...body.data,...Object.fromEntries([...new FormData(formHost.querySelector("form"))].filter(([k])=>["organisationId","managerId","instructorId"].includes(k)))};
      if(action==="DON_VI_XAC_NHAN")await api(`/api/tracking/dossiers/${d.id}/result/unit-confirm`,{method:"POST",body:{note:body.evidence}});
      else await api(`/api/quy-trinh/ho-so/${d.id}/dieu-chinh`,{method:"POST",body});
      await renderWorkflowProcess(document.querySelector("#content"),d.id);
    });
    const grid=formHost.querySelector(".form-grid");
    if(action==="DE_NGHI_DIEU_CHINH")grid.insertAdjacentHTML("afterbegin",`<label>Đề nghị<select name="result">${["DOI_DON_VI","DOI_PHU_TRACH","GIA_HAN","TAM_DUNG","TIEP_TUC","BIEN_BAN"].map(a=>`<option value="${a}">${flowText(a)}</option>`).join("")}</select></label>`);
    if(["GIOI_THIEU_DON_VI","PHE_DUYET_DIEU_CHINH"].includes(action)){
      const organisations=await api("/api/organisations"),contacts=await api(`/api/quy-trinh/ho-so/${d.id}/nguoi-phu-trach`);
      grid.insertAdjacentHTML("beforeend",`<label>Đơn vị đề xuất<select name="organisationId"><option value="">Chọn khi đổi đơn vị</option>${organisations.map(o=>`<option value="${o.id}">${escapeHtml(o.name)}</option>`).join("")}</select></label>${[["managerId","NGUOI_QUAN_LY_THUC_TAP","Người quản lý"],["instructorId","NGUOI_HUONG_DAN","Người hướng dẫn"]].map(([key,role,label])=>`<label>${label}<select name="${key}"><option value="">Chọn khi đổi phân công</option>${contacts.filter(a=>a.role===role).map(a=>`<option value="${a.accountId}">${escapeHtml(a.fullName)}</option>`).join("")}</select></label>`).join("")}`);
    }
    if(["GIA_HAN_TIM_DON_VI","PHE_DUYET_DIEU_CHINH","CHI_DAO_BGH"].includes(action))grid.insertAdjacentHTML("beforeend",'<label>Thời hạn / ngày kết thúc mới<input name="deadline" type="date"></label>');
    await bindEvidenceFields(formHost);
  });
}
async function renderSchoolPlans(root) {
  const rounds=await api("/api/quy-trinh/dot"),role=state.auth.role;
  root.innerHTML=intro("Kế hoạch Khoa và phê duyệt cấp trường","Phó khoa rà soát, Trưởng khoa duyệt; kế hoạch cần cấp trường phải được BGH đồng ý trước khi mở đăng ký.")+`<section class="card"><label>Đợt<select id="school-round">${rounds.map(r=>`<option value="${r.id}">${escapeHtml(r.name)} · ${escapeHtml(r.status)}</option>`).join("")}</select></label><div id="school-plan"></div></section>`;
  const draw=async()=>{const id=root.querySelector("#school-round").value;if(!id)return;const r=rounds.find(x=>x.id===Number(id)),p=await api(`/api/quy-trinh/dot/${id}/ke-hoach`),v=p.values,actions=[];
    if(role==="GIAO_VU"&&r.status==="NHAP")actions.push("CAU_HINH_KE_HOACH","GUI_DUYET_DOT");
    if(role==="PHO_KHOA"&&["NHAP","CHO_PHE_DUYET"].includes(r.status))actions.push("THAM_DINH_KE_HOACH");
    if(role==="TRUONG_KHOA"&&r.status==="CHO_PHE_DUYET"&&v.viceReviewed==="true")actions.push("PHE_DUYET_DOT");
    if(role==="GIAO_VU"&&r.status==="DA_PHE_DUYET")actions.push(v.requiresBGH==="true"&&v.schoolApproved!=="true"?"TRINH_BGH":"MO_DANG_KY");
    if(role==="BAN_GIAM_HIEU"&&v.stage==="CHO_BGH_PHE_DUYET")actions.push("BGH_PHE_DUYET","BGH_TRA_LAI");
    if(role==="GIAO_VU"&&v.stage==="BGH_TRA_LAI"){actions.length=0;actions.push("KHAC_PHUC_KE_HOACH");}
    const host=root.querySelector("#school-plan");host.innerHTML=`<p>${escapeHtml(r.startDate)} – ${escapeHtml(r.endDate)} · ${escapeHtml(r.proposal)}</p><p>Cấp trường: ${v.requiresBGH==="true"?"Cần BGH phê duyệt":"Khoa phê duyệt"} · ${escapeHtml(flowText(v.stage))}</p><div class="row-actions">${actions.map(a=>`<button data-plan="${a}">${escapeHtml(flowText(a))}</button>`).join("")}</div><div data-plan-form></div><h3>Lịch sử kế hoạch</h3>${renderFlowHistory(p.transfers)}`;
    host.querySelectorAll("[data-plan]").forEach(b=>b.onclick=()=>{
      const action=b.dataset.plan,formHost=host.querySelector("[data-plan-form]");
      renderProcessForm(formHost,action,[],async body=>{
        if(["GUI_DUYET_DOT","PHE_DUYET_DOT","MO_DANG_KY"].includes(action))await api(`/api/rounds/${id}/status`,{method:"PUT",body:{status:action==="GUI_DUYET_DOT"?"CHO_PHE_DUYET":action==="PHE_DUYET_DOT"?"DA_PHE_DUYET":"MO_DANG_KY"}});
        else {body.data={...body.data,requiresBGH:formHost.querySelector('[name="requiresBGH"]')?.checked?"true":"false"};await api(`/api/quy-trinh/dot/${id}/ke-hoach`,{method:"POST",body});}
        await renderSchoolPlans(root);
      });
      if(action==="CAU_HINH_KE_HOACH")formHost.querySelector(".form-grid").insertAdjacentHTML("afterbegin",'<label><input name="requiresBGH" type="checkbox">Quy chế yêu cầu BGH phê duyệt</label>');
    });
  };root.querySelector("#school-round").onchange=draw;await draw();
}
