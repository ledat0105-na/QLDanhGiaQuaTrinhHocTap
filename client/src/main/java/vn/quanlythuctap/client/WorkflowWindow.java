package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.*;
import java.awt.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;

final class WorkflowWindow extends JFrame {
    record Entry(long id,String name){public String toString(){return name;}}
    record Action(String code,String label){public String toString(){return label;}}
    private final Session actor;
    private final UnifiedSocketClient socket;
    private final String base;
    private final ObjectMapper json=new ObjectMapper();
    private final HttpClient http=HttpClient.newHttpClient();
    private final JComboBox<String> mode=new JComboBox<>(new String[]{"Hồ sơ","Xét sơ bộ","Kế hoạch"});
    private final JComboBox<Entry> targets=new JComboBox<>();
    private final JComboBox<Action> actions=new JComboBox<>();
    private final JTextArea history=new JTextArea(22,80);
    private final JLabel message=new JLabel(" ");
    private final JButton execute=new JButton("Thực hiện"),refresh=new JButton("Tải lại"),upload=new JButton("Tải minh chứng");
    private final JPanel creditPanel=new JPanel(new BorderLayout(6,6));
    private final JComboBox<String> majorFilter=new JComboBox<>(),classFilter=new JComboBox<>();
    private final JTextField thresholdInput=new JTextField(5);
    private final JButton saveThresholdBtn=new JButton("Lưu ngưỡng"),saveCreditsBtn=new JButton("Lưu tín chỉ"),
            proposeCreditsBtn=new JButton("Gửi đề xuất SV đạt"),verifyPassBtn=new JButton("Xác minh đạt"),
            verifyRejectBtn=new JButton("Trả lại"),creditHistoryBtn=new JButton("Lịch sử");
    private final DefaultTableModel creditModel=new DefaultTableModel(
            new String[]{"ID","MSSV","Họ tên","Ngành","Lớp","Tín chỉ tích lũy","Ngưỡng","Kết quả","Xác minh","Người nhập","Cập nhật"},0){
        @Override public boolean isCellEditable(int row,int col){return col==5&&"NHAN_VIEN_DAO_TAO".equals(actor.role());}
    };
    private final JTable creditTable=new JTable(creditModel);
    private final JSplitPane centerSplit;
    private List<JsonNode> creditRows=List.of();
    private List<JsonNode> creditThresholds=List.of();
    private boolean updatingCreditFilters=false;
    private List<JsonNode> rows=List.of();

    WorkflowWindow(Session actor,String base){
        this(actor,null,base);
    }

    WorkflowWindow(Session actor,UnifiedSocketClient socket,String base){
        super("Quy trình thực tập · "+actor.name());this.actor=actor;this.socket=socket;this.base=base.replaceAll("/$","");
        UiTheme.installGlobalDefaults();
        getContentPane().setBackground(UiTheme.BG_APP);
        UiTheme.styleCombo(mode);UiTheme.styleCombo(targets);UiTheme.styleCombo(actions);
        UiTheme.stylePrimaryButton(execute);UiTheme.styleSecondaryButton(refresh);UiTheme.styleSecondaryButton(upload);
        JPanel bar=new JPanel(new FlowLayout(FlowLayout.LEFT,8,8));
        bar.setBackground(UiTheme.BG_CARD);
        bar.setBorder(BorderFactory.createMatteBorder(0,0,1,0,UiTheme.BORDER));
        for(var c:new JComponent[]{mode,targets,refresh,actions,execute,upload})bar.add(c);
        add(bar,BorderLayout.NORTH);
        history.setEditable(false);history.setFont(UiTheme.FONT_BODY);history.setBackground(UiTheme.BG_CARD);
        history.setBorder(BorderFactory.createEmptyBorder(10,12,10,12));
        buildCreditPanel();
        var historyScroll=new JScrollPane(history);UiTheme.styleScroll(historyScroll);
        historyScroll.setBorder(UiTheme.cardBorder("Lịch sử bàn giao & xử lý quy trình"));
        centerSplit=new JSplitPane(JSplitPane.VERTICAL_SPLIT,creditPanel,historyScroll);
        centerSplit.setResizeWeight(0.52);centerSplit.setBorder(BorderFactory.createEmptyBorder(8,10,8,10));
        add(centerSplit,BorderLayout.CENTER);
        message.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1,0,0,0,UiTheme.BORDER),
                BorderFactory.createEmptyBorder(7,12,7,12)));
        message.setForeground(UiTheme.TEXT_SECONDARY);
        add(message,BorderLayout.SOUTH);setSize(1200,720);setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);refresh.addActionListener(e->load());mode.addActionListener(e->load());targets.addActionListener(e->select());execute.addActionListener(e->perform());upload.addActionListener(e->upload());load();
    }
    String collection(){return mode.getSelectedIndex()==0?"/api/quy-trinh/ho-so":mode.getSelectedIndex()==1?"/api/quy-trinh/so-bo":"/api/quy-trinh/dot";}
    long id(){return targets.getSelectedItem()==null?0:((Entry)targets.getSelectedItem()).id();}
    String resource(){return mode.getSelectedIndex()==1?"sinh-vien":"ho-so";}
    void add(String code,String label){actions.addItem(new Action(code,label));}
    void load(){
        String path=collection();
        String socketAction=mode.getSelectedIndex()==0?"WF_CASES":mode.getSelectedIndex()==1?"WF_CANDIDATES":"WF_ROUNDS";
        work(()->socket!=null?socket.send(socketAction,actor.token(),null).payload():call("GET",path,null),data->{
            var list=new ArrayList<JsonNode>();data.forEach(list::add);rows=list;targets.removeAllItems();
            for(var r:rows){
                var d=r.has("dossier")?r.path("dossier"):r.has("student")?r.path("student"):r;
                targets.addItem(new Entry(d.has("studentId")&&!d.has("id")?d.path("studentId").asLong():d.path("id").asLong(),d.has("studentName")?d.path("studentCode").asText()+" · "+d.path("studentName").asText():d.has("fullName")?d.path("studentCode").asText()+" · "+d.path("fullName").asText():d.path("name").asText()));
            }
            select();
            refreshCreditPanel();
        });
    }
    void select(){
        actions.removeAllItems();int i=targets.getSelectedIndex();if(i<0||i>=rows.size())return;var row=rows.get(i);String role=actor.role(),stage=row.path("process").path("values").path("stage").asText();
        StringBuilder text=new StringBuilder(targets.getSelectedItem()+"\n"+stage+"\n");for(var event:row.path("process").path("transfers")){text.append("\n").append(event.path("at").asText()).append(" · ").append(event.path("senderName").asText()).append(" → ");for(var r:event.path("recipients"))text.append(r.path("name").asText()).append("; ");text.append("\n").append(event.path("note").asText());}history.setText(text.toString());history.setCaretPosition(0);
        if(mode.getSelectedIndex()==1){
            if(role.equals("NHAN_VIEN_DAO_TAO")||role.equals("NHAN_VIEN_CTSV"))add("DE_XUAT","Đề xuất sinh viên");
            if(role.contains("DAO_TAO")){add("SO_BO_DAO_TAO","Kiểm tra/duyệt học vụ");add("BAN_GIAO_KHOA","Bàn giao Khoa");}
            if(role.contains("CTSV"))add("SO_BO_CTSV","Kiểm tra/duyệt CTSV");
            if(role.startsWith("PHO_PHONG"))add("XU_LY_NGOAI_LE_SO_BO","Xử lý ngoại lệ");
        }else if(mode.getSelectedIndex()==2){
            if(role.equals("GIAO_VU")){add("CAU_HINH_KE_HOACH","Cấu hình cấp trường");add("GUI_DUYET_DOT","Gửi Trưởng khoa duyệt");add("TRINH_BGH","Trình BGH");add("KHAC_PHUC_KE_HOACH","Nộp khắc phục");add("MO_DANG_KY","Mở đăng ký");}
            if(role.equals("PHO_KHOA"))add("THAM_DINH_KE_HOACH","Rà soát kế hoạch");
            if(role.equals("TRUONG_KHOA"))add("PHE_DUYET_DOT","Duyệt kế hoạch");
            if(role.equals("BAN_GIAM_HIEU")){add("BGH_PHE_DUYET","BGH phê duyệt");add("BGH_TRA_LAI","BGH trả lại");}
        }else{
            if(role.equals("GIAO_VU")){
                if(stage.equals("GIAO_VU_VONG_1"))add("KIEM_TRA_VONG_1","Kiểm tra vòng 1");
                if(stage.equals("GIAO_VU_VONG_2"))add("KIEM_TRA_VONG_2","Kiểm tra vòng 2");
                if(Set.of("GIAO_VU_VONG_1","GIAO_VU_VONG_2","CHO_XAC_MINH").contains(stage))add("TRA_BO_SUNG","Trả bổ sung");
                if(stage.equals("GIAO_VU_KIEM_TRA_CUOI_KY")){add("FINAL_CHECK","Kiểm tra cuối kỳ");add("TRA_HO_SO_CUOI_KY","Trả hồ sơ cuối kỳ");}
            }
            if((role.contains("DAO_TAO")||role.contains("CTSV"))&&Set.of("CHO_XAC_MINH","CHO_PHO_PHONG_DAO_TAO","CHO_PHO_PHONG_CTSV").contains(stage))add("VERIFY","Xác minh / duyệt xác nhận");
            if(role.startsWith("PHO_PHONG")&&stage.equals("CHO_XU_LY_NGOAI_LE"))add("XU_LY_NGOAI_LE","Xử lý ngoại lệ");
            if(role.equals("PHO_KHOA")){if(stage.equals("CHO_PHO_KHOA"))add("REVIEW","Thẩm định cho đi");if(stage.equals("CHO_PHO_KHOA_KET_QUA"))add("FINAL_REVIEW","Thẩm định kết quả");if(stage.equals("CHO_PHO_KHOA_DIEU_CHINH")){add("THAM_DINH_DIEU_CHINH","Thẩm định điều chỉnh");add("TU_CHOI_DIEU_CHINH","Trả đề nghị");}}
            if(role.equals("TRUONG_KHOA")){if(stage.equals("CHO_TRUONG_KHOA")){add("APPROVE","Duyệt cho đi");add("REJECT","Từ chối cho đi");}if(stage.equals("CHO_KHOA_PHE_DUYET_KET_QUA")){add("FINAL_APPROVE","Duyệt kết quả");add("FINAL_RETURN","Trả kết quả");}if(stage.equals("CHO_TRUONG_KHOA_DIEU_CHINH"))add("PHE_DUYET_DIEU_CHINH","Quyết định điều chỉnh");if(row.path("dossier").path("status").asText().equals("CHO_GOI_DON_VI")){add("GIOI_THIEU_DON_VI","Giới thiệu đơn vị");add("GIA_HAN_TIM_DON_VI","Gia hạn tìm đơn vị");add("DUNG_HO_SO","Dừng hồ sơ");}}
            if(role.equals("SINH_VIEN")&&Set.of("DANG_THUC_TAP","GIAO_VU_KIEM_TRA_CUOI_KY","CHO_BO_SUNG_CUOI_KY").contains(stage))add("REPORT","Nộp báo cáo");
            if(role.equals("NGUOI_QUAN_LY_THUC_TAP")&&stage.equals("DANG_THUC_TAP"))add("TONG_HOP_DON_VI","Tổng hợp đánh giá");
            if(role.equals("DON_VI_THUC_TAP")&&stage.equals("CHO_DON_VI_XAC_NHAN")){add("UNIT_CONFIRM","Xác nhận hoàn thành");add("TRA_LAI_TONG_HOP","Trả tổng hợp");}
            if(Set.of("SINH_VIEN","GIAO_VU","NGUOI_QUAN_LY_THUC_TAP","NGUOI_HUONG_DAN","GIANG_VIEN_HUONG_DAN").contains(role)&&stage.equals("DANG_THUC_TAP"))add("DE_NGHI_DIEU_CHINH","Đề nghị điều chỉnh / sự cố");
            if(role.contains("DAO_TAO")&&stage.equals("CHO_DAO_TAO_GHI_NHAN"))add("RECORD","Ghi nhận chính thức");
            if(role.equals("BAN_GIAM_HIEU"))add("CHI_DAO_BGH","Chỉ đạo xử lý");
        }execute.setEnabled(actions.getItemCount()>0);
    }
    void perform(){var action=(Action)actions.getSelectedItem();if(action==null)return;long targetId=id();String collection=collection();
        work(()->{
            var data=new ArrayList<JsonNode>();
            if(mode.getSelectedIndex()!=2){
                JsonNode evNode=socket!=null?socket.send("EVIDENCE_LIST",actor.token(),Map.of("resource",resource(),"id",targetId)).payload():call("GET","/api/minh-chung/"+resource()+"/"+targetId,null);
                evNode.forEach(data::add);
            }
            return data;
        },assets->{
            JTextArea note=new JTextArea(4,40);JTextField deadline=new JTextField();JComboBox<String> evidence=new JComboBox<>();evidence.addItem("Chọn minh chứng");assets.forEach(a->evidence.addItem(a.path("filename").asText()+" · bản "+a.path("version").asInt()));
            String[] results=action.code().equals("DE_NGHI_DIEU_CHINH")?new String[]{"DOI_DON_VI","DOI_PHU_TRACH","GIA_HAN","TAM_DUNG","TIEP_TUC","BIEN_BAN"}:action.code().contains("NGOAI_LE")?new String[]{"KIEM_TRA_LAI","KHONG_DAT"}:new String[]{"DAT","CAN_BO_SUNG","KHONG_DAT","CHO_NGOAI_LE"};
            JComboBox<String> result=new JComboBox<>(results);JCheckBox school=new JCheckBox("Quy chế yêu cầu BGH phê duyệt");
            String[] keys=action.code().equals("KIEM_TRA_VONG_1")?new String[]{"DON_DANG_KY","MINH_CHUNG"}:action.code().equals("KIEM_TRA_VONG_2")?new String[]{"DON_VI","VI_TRI","MO_TA","THOI_GIAN","NGUOI_HUONG_DAN","DIEU_KIEN"}:new String[]{"BAO_CAO","NHAT_KY","PHIEU_NHAN_XET","PHIEU_DIEM","XAC_NHAN_DON_VI","DE_CUONG"};
            JList<String> checks=new JList<>(keys);JTextField unit=new JTextField(),manager=new JTextField(),instructor=new JTextField();
            JPanel form=new JPanel();form.setLayout(new BoxLayout(form,BoxLayout.Y_AXIS));form.add(new JLabel("Căn cứ / ý kiến"));form.add(new JScrollPane(note));form.add(new JLabel("Minh chứng"));form.add(evidence);form.add(new JLabel("Kết luận / đề nghị"));form.add(result);form.add(new JLabel("Thời hạn yyyy-MM-dd"));form.add(deadline);
            if(action.code().equals("PHE_DUYET_DIEU_CHINH")||action.code().equals("GIOI_THIEU_DON_VI")){form.add(new JLabel("Đơn vị mới (mã danh mục)"));form.add(unit);form.add(new JLabel("Quản lý mới (mã tài khoản)"));form.add(manager);form.add(new JLabel("Hướng dẫn mới (mã tài khoản)"));form.add(instructor);}
            if(action.code().equals("CAU_HINH_KE_HOACH"))form.add(school);if(action.code().startsWith("KIEM_TRA")||action.code().equals("FINAL_CHECK")){form.add(new JLabel("Chọn đủ các mục đã kiểm tra (Ctrl chọn nhiều)"));form.add(new JScrollPane(checks));}
            if(JOptionPane.showConfirmDialog(this,new JScrollPane(form),action.label(),JOptionPane.OK_CANCEL_OPTION)!=JOptionPane.OK_OPTION)return;
            if(note.getText().isBlank()){JOptionPane.showMessageDialog(this,"Cần ghi căn cứ xử lý.");return;}
            Map<String,Object> body=new LinkedHashMap<>();body.put("action",action.code());body.put("note",note.getText());body.put("evidence",evidence.getSelectedIndex()>0?"asset:"+assets.get(evidence.getSelectedIndex()-1).path("id").asText():"Hồ sơ kế hoạch");body.put("result",result.getSelectedItem());body.put("deadline",deadline.getText().isBlank()?null:deadline.getText());body.put("checklist",checks.getSelectedValuesList());body.put("data",Map.of("organisationId",unit.getText(),"managerId",manager.getText(),"instructorId",instructor.getText(),"requiresBGH",Boolean.toString(school.isSelected())));
            String path=collection+"/"+targetId,code=action.code();
            String sockAction;
            Map<String,Object> sockPayload=new LinkedHashMap<>();
            if(mode.getSelectedIndex()==2){
                path+="/ke-hoach";
                if(Set.of("GUI_DUYET_DOT","PHE_DUYET_DOT","MO_DANG_KY").contains(code)){
                    path="/api/rounds/"+targetId+"/status";
                    String st=code.equals("GUI_DUYET_DOT")?"CHO_PHE_DUYET":code.equals("PHE_DUYET_DOT")?"DA_PHE_DUYET":"MO_DANG_KY";
                    body=Map.of("status",st);
                    sockAction="CHANGE_PLAN_ROUND_STATUS";
                    sockPayload.put("roundId",targetId);sockPayload.put("status",st);
                }else{
                    sockAction="WF_PLAN_STEP";
                    sockPayload.put("roundId",targetId);sockPayload.put("command",body);
                }
            }else if(mode.getSelectedIndex()==1){
                sockAction="WF_PRELIMINARY";
                sockPayload.put("studentId",targetId);sockPayload.put("command",body);
            }else{
                if(code.equals("VERIFY")){
                    path="/api/dossiers/"+targetId+"/verification";body.put("passed",result.getSelectedItem().equals("DAT"));body.put("reason",note.getText());
                    sockAction="WF_DOSSIER_VERIFY";
                    sockPayload.putAll(body);sockPayload.put("dossierId",targetId);
                }else if(code.equals("REPORT")){
                    path+="/bao-cao";sockAction="WF_FINAL_REPORT";
                    sockPayload.put("dossierId",targetId);sockPayload.put("command",body);
                }else if(code.equals("FINAL_CHECK")){
                    path+="/kiem-tra-cuoi-ky";sockAction="WF_FINAL_CHECKLIST";
                    sockPayload.put("dossierId",targetId);sockPayload.put("command",body);
                }else if(code.equals("REVIEW")){
                    path="/api/dossiers/"+targetId+"/faculty-review";body=Map.of("comment",note.getText());
                    sockAction="WF_DOSSIER_FACULTY_REVIEW";
                    sockPayload.put("dossierId",targetId);sockPayload.put("comment",note.getText());
                }else if(code.equals("APPROVE")||code.equals("REJECT")){
                    path="/api/dossiers/"+targetId+"/decision";body=Map.of("approve",code.equals("APPROVE"),"reason",note.getText());
                    sockAction="DECIDE_DOSSIER";
                    sockPayload.put("dossierId",targetId);sockPayload.put("approve",code.equals("APPROVE"));sockPayload.put("reason",note.getText());
                }else if(Set.of("FINAL_REVIEW","FINAL_APPROVE","FINAL_RETURN","UNIT_CONFIRM","RECORD").contains(code)){
                    path="/api/tracking/dossiers/"+targetId+"/result/"+(code.equals("FINAL_REVIEW")?"faculty-review":code.equals("RECORD")?"academic-record":code.equals("UNIT_CONFIRM")?"unit-confirm":"faculty-approve");
                    body=code.equals("FINAL_REVIEW")?Map.of("comment",note.getText()):code.equals("RECORD")?Map.of("note",note.getText()):code.equals("UNIT_CONFIRM")?Map.of("note",body.get("evidence")):Map.of("approve",code.equals("FINAL_APPROVE"),"reason",note.getText());
                    sockAction=code.equals("FINAL_REVIEW")?"TRACKING_FACULTY_REVIEW":code.equals("RECORD")?"TRACKING_ACADEMIC_RECORD":code.equals("UNIT_CONFIRM")?"TRACKING_UNIT_CONFIRM":"TRACKING_FACULTY_APPROVE";
                    sockPayload.putAll(body);sockPayload.put("dossierId",targetId);
                }else if(!Set.of("KIEM_TRA_VONG_1","KIEM_TRA_VONG_2","TRA_BO_SUNG","XU_LY_NGOAI_LE","TRA_HO_SO_CUOI_KY").contains(code)){
                    path+="/dieu-chinh";sockAction="WF_DOSSIER_ADJUST";
                    sockPayload.put("dossierId",targetId);sockPayload.put("command",body);
                }else{
                    sockAction="WF_DOSSIER_PROCESS";
                    sockPayload.put("dossierId",targetId);sockPayload.put("command",body);
                }
            }
            String finalPath=path;Map<String,Object> payload=body;
            work(()->socket!=null?socket.send(sockAction,actor.token(),sockPayload).payload():call(finalPath.endsWith("/status")?"PUT":"POST",finalPath,payload),r->{message.setText("Đã lưu và bàn giao.");load();});
        });
    }
    void upload(){if(mode.getSelectedIndex()==2||id()==0)return;JFileChooser chooser=new JFileChooser();if(chooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;String category=(String)JOptionPane.showInputDialog(this,"Loại minh chứng","Tải tệp",JOptionPane.QUESTION_MESSAGE,null,new String[]{"HOC_VU","CTSV","BAO_CAO","XAC_NHAN_DON_VI","BIEN_BAN","PHU_LUC","SAN_PHAM"},"PHU_LUC");if(category==null)return;String endpoint="/api/minh-chung/"+resource()+"/"+id();Path file=chooser.getSelectedFile().toPath();
        work(()->{String boundary="SwingEvidence"+System.nanoTime();byte[] head=("--"+boundary+"\r\nContent-Disposition: form-data; name=\"category\"\r\n\r\n"+category+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+file.getFileName().toString().replace("\"","") +"\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8),tail=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);var req=HttpRequest.newBuilder(URI.create(base+endpoint)).header("Authorization","Bearer "+actor.token()).header("Content-Type","multipart/form-data; boundary="+boundary).POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofByteArray(head),HttpRequest.BodyPublishers.ofFile(file),HttpRequest.BodyPublishers.ofByteArray(tail))).build();var response=http.send(req,HttpResponse.BodyHandlers.ofString());if(response.statusCode()!=200)throw new Exception(json.readTree(response.body()).path("message").asText());return response.body();},r->message.setText("Đã lưu tệp minh chứng và phiên bản."));
    }
    JsonNode call(String method,String path,Object body)throws Exception{var builder=HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer "+actor.token());if(body!=null)builder.header("Content-Type","application/json");var response=http.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());var data=json.readTree(response.body());if(response.statusCode()>=400)throw new Exception(data.path("message").asText("Không thực hiện được yêu cầu"));return data;}
    <T>void work(java.util.concurrent.Callable<T> task,java.util.function.Consumer<T> success){message.setText("Đang xử lý…");execute.setEnabled(false);new SwingWorker<T,Void>(){protected T doInBackground()throws Exception{return task.call();}protected void done(){try{success.accept(get());}catch(Exception e){JOptionPane.showMessageDialog(WorkflowWindow.this,(e.getCause()==null?e:e.getCause()).getMessage(),"Không thực hiện được",JOptionPane.ERROR_MESSAGE);message.setText("Thao tác chưa được lưu.");}finally{execute.setEnabled(actions.getItemCount()>0);}}}.execute();}

    private boolean isCreditPanelRole(){
        return socket!=null&&mode.getSelectedIndex()==1&&Set.of("NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO").contains(actor.role());
    }
    private void buildCreditPanel(){
        creditPanel.setBackground(UiTheme.BG_CARD);
        creditPanel.setBorder(UiTheme.cardBorder("Bước 1 · Nhập tín chỉ & Xét sơ bộ theo Ngành / Lớp"));
        UiTheme.styleCombo(majorFilter);UiTheme.styleCombo(classFilter);UiTheme.styleInput(thresholdInput);
        UiTheme.styleSecondaryButton(saveThresholdBtn);
        UiTheme.stylePrimaryButton(saveCreditsBtn);
        UiTheme.styleSuccessButton(proposeCreditsBtn);
        UiTheme.styleSuccessButton(verifyPassBtn);
        UiTheme.styleDangerButton(verifyRejectBtn);
        UiTheme.styleSecondaryButton(creditHistoryBtn);
        var top=new JPanel(new FlowLayout(FlowLayout.LEFT,8,4));top.setBackground(UiTheme.BG_CARD);
        top.add(new JLabel("Ngành:"));top.add(majorFilter);
        top.add(new JLabel("Lớp:"));top.add(classFilter);
        top.add(new JLabel("Ngưỡng tín chỉ:"));top.add(thresholdInput);top.add(saveThresholdBtn);
        var btns=new JPanel(new FlowLayout(FlowLayout.LEFT,6,4));btns.setBackground(UiTheme.BG_CARD);
        for(var b:new JButton[]{saveCreditsBtn,proposeCreditsBtn,verifyPassBtn,verifyRejectBtn,creditHistoryBtn})btns.add(b);
        var header=new JPanel(new BorderLayout());header.setBackground(UiTheme.BG_CARD);header.add(top,BorderLayout.NORTH);header.add(btns,BorderLayout.SOUTH);
        creditPanel.add(header,BorderLayout.NORTH);
        UiTheme.styleTable(creditTable,7,8);
        var creditScroll=new JScrollPane(creditTable);UiTheme.styleScroll(creditScroll);
        creditPanel.add(creditScroll,BorderLayout.CENTER);
        majorFilter.addActionListener(e->{if(!updatingCreditFilters)applyCreditFilters();});
        classFilter.addActionListener(e->{if(!updatingCreditFilters)renderCreditTable();});
        saveThresholdBtn.addActionListener(e->saveThreshold());
        saveCreditsBtn.addActionListener(e->saveCredits());
        proposeCreditsBtn.addActionListener(e->proposeQualifiedCredits());
        verifyPassBtn.addActionListener(e->verifyCredits(true));
        verifyRejectBtn.addActionListener(e->verifyCredits(false));
        creditHistoryBtn.addActionListener(e->showCreditHistory());
        creditPanel.setVisible(false);
    }
    private void refreshCreditPanel(){
        boolean show=isCreditPanelRole();
        creditPanel.setVisible(show);
        centerSplit.setDividerLocation(show?310:0);
        if(!show)return;
        boolean isStaff="NHAN_VIEN_DAO_TAO".equals(actor.role());
        boolean isDeputy="PHO_PHONG_DAO_TAO".equals(actor.role());
        saveCreditsBtn.setVisible(isStaff);proposeCreditsBtn.setVisible(isStaff);
        saveThresholdBtn.setVisible(isDeputy);thresholdInput.setEditable(isDeputy);
        verifyPassBtn.setVisible(isDeputy);verifyRejectBtn.setVisible(isDeputy);
        work(()->socket.send("WF_CREDIT_CLASS_VIEW",actor.token(),Map.of()).payload(),data->{
            var thr=new ArrayList<JsonNode>();data.path("thresholds").forEach(thr::add);creditThresholds=thr;
            var rec=new ArrayList<JsonNode>();data.path("records").forEach(rec::add);creditRows=rec;
            updatingCreditFilters=true;
            String prevMajor=(String)majorFilter.getSelectedItem();
            majorFilter.removeAllItems();majorFilter.addItem("Tất cả");
            var majors=new TreeSet<String>();
            for(var r:creditRows)if(!r.path("major").asText().isBlank())majors.add(r.path("major").asText());
            for(var m:majors)majorFilter.addItem(m);
            if(prevMajor!=null&&majors.contains(prevMajor))majorFilter.setSelectedItem(prevMajor);
            else if(!majors.isEmpty())majorFilter.setSelectedIndex(1);
            updatingCreditFilters=false;
            applyCreditFilters();
        });
    }
    private void applyCreditFilters(){
        updatingCreditFilters=true;
        String selMajor=(String)majorFilter.getSelectedItem();
        String prevClass=(String)classFilter.getSelectedItem();
        classFilter.removeAllItems();classFilter.addItem("Tất cả");
        var classes=new TreeSet<String>();
        for(var r:creditRows){
            if(selMajor==null||"Tất cả".equals(selMajor)||selMajor.equals(r.path("major").asText())){
                if(!r.path("className").asText().isBlank())classes.add(r.path("className").asText());
            }
        }
        for(var c:classes)classFilter.addItem(c);
        if(prevClass!=null&&classes.contains(prevClass))classFilter.setSelectedItem(prevClass);
        thresholdInput.setText("");
        if(selMajor!=null&&!"Tất cả".equals(selMajor)){
            for(var t:creditThresholds)if(selMajor.equalsIgnoreCase(t.path("major").asText()))thresholdInput.setText(t.path("requiredCredits").asText());
        }
        updatingCreditFilters=false;
        renderCreditTable();
    }
    private void renderCreditTable(){
        String selMajor=(String)majorFilter.getSelectedItem(),selClass=(String)classFilter.getSelectedItem();
        creditModel.setRowCount(0);
        for(var r:creditRows){
            if(selMajor!=null&&!"Tất cả".equals(selMajor)&&!selMajor.equals(r.path("major").asText()))continue;
            if(selClass!=null&&!"Tất cả".equals(selClass)&&!selClass.equals(r.path("className").asText()))continue;
            creditModel.addRow(new Object[]{
                    r.path("studentId").asLong(),r.path("studentCode").asText(),r.path("fullName").asText(),
                    r.path("major").asText(),r.path("className").asText(),
                    r.path("credits").isNull()?"":r.path("credits").asText(),
                    r.path("requiredCredits").isNull()?"Chưa cấu hình":r.path("requiredCredits").asText(),
                    r.path("result").asText(),r.path("verificationStatus").asText(),
                    r.path("enteredBy").asText(),r.path("enteredAt").isNull()?"":r.path("enteredAt").asText()
            });
        }
    }
    private void saveThreshold(){
        String selMajor=(String)majorFilter.getSelectedItem();
        if(selMajor==null||"Tất cả".equals(selMajor)){JOptionPane.showMessageDialog(this,"Chọn một ngành cụ thể để cấu hình ngưỡng tín chỉ.");return;}
        int req;try{req=Integer.parseInt(thresholdInput.getText().trim());}catch(NumberFormatException e){JOptionPane.showMessageDialog(this,"Ngưỡng tín chỉ phải là số nguyên dương.");return;}
        work(()->socket.send("WF_CREDIT_THRESHOLD_SAVE",actor.token(),Map.of("major",selMajor,"requiredCredits",req)).payload(),r->{message.setText("Đã lưu ngưỡng tín chỉ cho ngành "+selMajor+".");refreshCreditPanel();});
    }
    private void saveCredits(){
        if(creditTable.isEditing())creditTable.getCellEditor().stopCellEditing();
        int row=creditTable.getSelectedRow();
        if(row<0){JOptionPane.showMessageDialog(this,"Chọn một dòng sinh viên trong bảng để lưu tín chỉ.");return;}
        long sid=((Number)creditModel.getValueAt(row,0)).longValue();
        String raw=Objects.toString(creditModel.getValueAt(row,5),"").trim();
        Map<String,Object> payload=new LinkedHashMap<>();payload.put("studentId",sid);payload.put("credits",raw.isEmpty()?null:raw);payload.put("note","Nhập thủ công theo lớp");
        work(()->socket.send("WF_CREDIT_SAVE",actor.token(),payload).payload(),r->{message.setText("Đã lưu số tín chỉ và đối chiếu tự động.");refreshCreditPanel();});
    }
    private void verifyCredits(boolean approved){
        int row=creditTable.getSelectedRow();
        if(row<0){JOptionPane.showMessageDialog(this,"Chọn một sinh viên để xác minh tín chỉ.");return;}
        long sid=((Number)creditModel.getValueAt(row,0)).longValue();
        String reason=approved?"Đã đối chiếu hồ sơ gốc":JOptionPane.showInputDialog(this,"Nhập lý do trả lại kết quả tín chỉ:");
        if(!approved&&(reason==null||reason.isBlank()))return;
        work(()->socket.send("WF_CREDIT_VERIFY",actor.token(),Map.of("studentId",sid,"approved",approved,"reason",reason==null?"":reason)).payload(),r->{message.setText(approved?"Đã xác minh đạt tín chỉ.":"Đã trả lại kết quả tín chỉ.");refreshCreditPanel();});
    }
    private void proposeQualifiedCredits(){
        var ids=new ArrayList<Long>();
        for(int i=0;i<creditModel.getRowCount();i++){
            if("DAT".equals(creditModel.getValueAt(i,7))&&"DA_XAC_MINH".equals(creditModel.getValueAt(i,8))){
                ids.add(((Number)creditModel.getValueAt(i,0)).longValue());
            }
        }
        if(ids.isEmpty()){JOptionPane.showMessageDialog(this,"Chưa có sinh viên nào đạt và được Phó phòng xác minh tín chỉ.");return;}
        work(()->socket.send("WF_CREDIT_PROPOSE",actor.token(),Map.of("studentIds",ids,"note","Đề xuất xét sơ bộ từ đối soát tín chỉ theo lớp")).payload(),r->{message.setText("Đã gửi đề xuất xét sơ bộ cho "+ids.size()+" sinh viên đạt.");load();});
    }
    private void showCreditHistory(){
        int row=creditTable.getSelectedRow();
        if(row<0){JOptionPane.showMessageDialog(this,"Chọn sinh viên để xem lịch sử tín chỉ.");return;}
        long sid=((Number)creditModel.getValueAt(row,0)).longValue();
        work(()->socket.send("WF_CREDIT_HISTORY",actor.token(),Map.of("studentId",sid)).payload(),arr->{
            var sb=new StringBuilder();
            arr.forEach(h->sb.append(h.path("at").asText()).append(" · ").append(h.path("actorName").asText())
                    .append(" · ").append(h.path("action").asText()).append(" (")
                    .append(h.path("oldCredits").isNull()?"-":h.path("oldCredits").asText()).append(" → ")
                    .append(h.path("newCredits").isNull()?"-":h.path("newCredits").asText()).append(") · ")
                    .append(h.path("result").asText()).append(" / ").append(h.path("verificationStatus").asText())
                    .append(h.path("note").asText().isBlank()?"":" · "+h.path("note").asText()).append("\n"));
            JOptionPane.showMessageDialog(this,sb.length()==0?"Chưa có lịch sử thay đổi.":sb.toString(),"Lịch sử tín chỉ",JOptionPane.INFORMATION_MESSAGE);
        });
    }
}
