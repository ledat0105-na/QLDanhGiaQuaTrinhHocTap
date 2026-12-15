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
import vn.quanlythuctap.client.ui.BarChart;
import vn.quanlythuctap.client.ui.Icons;
import vn.quanlythuctap.client.ui.LabeledField;
import vn.quanlythuctap.client.ui.PillBadge;
import vn.quanlythuctap.client.ui.RoundedPanel;
import vn.quanlythuctap.client.ui.UiDialog;

final class WorkflowWindow extends JFrame {
    record Entry(long id,String name){public String toString(){return name;}}
    record Action(String code,String label){public String toString(){return label;}}
    private final Session actor;
    private final UnifiedSocketClient socket;
    private final String base;
    private final Runnable onDataChanged;
    private final ObjectMapper json=new ObjectMapper();
    private final HttpClient http=HttpClient.newHttpClient();
    private final JComboBox<String> mode=new JComboBox<>(new String[]{"Hồ sơ","Xét sơ bộ","Kế hoạch"});
    private final JComboBox<Entry> targets=new JComboBox<>();
    private final JComboBox<Action> actions=new JComboBox<>();
    private final JTextArea history=new JTextArea(22,80);
    private final JPanel historyTimeline=new JPanel();
    private final JScrollPane historyScroll=new JScrollPane(historyTimeline);
    private final JLabel message=new JLabel(" ");
    private final JButton execute=new JButton("Thực hiện"),refresh=new JButton("Tải lại"),upload=new JButton("Tải minh chứng"),viewEvidence=new JButton("Xem / Tải tệp"),exportBtn=new JButton("Xuất báo cáo"),trackingBtn=new JButton("Theo dõi & Đánh giá"),documentsBtn=new JButton("Văn bản & Ký duyệt");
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
    private final PillBadge stageBadge=new PillBadge("Sẵn sàng",vn.quanlythuctap.client.ui.UiTheme.Tone.NEUTRAL);
    private final JComboBox<String> queueFilter=new JComboBox<>(new String[]{"Tất cả","Việc cần làm"});
    private final JButton backBtn=new JButton("\u2190 Quay lại");
    private final JButton bellBtn=new JButton("Thông báo (0)");
    private final javax.swing.Timer notifyPoller;
    private final RoundedPanel bghDashboard=new RoundedPanel(new BorderLayout(0,UiTheme.SP_2),UiTheme.SP_2);
    private final JLabel[] bghCounts=new JLabel[6];
    private final BarChart bghChart=new BarChart();
    private List<JsonNode> creditRows=List.of();
    private List<JsonNode> creditThresholds=List.of();
    private boolean updatingCreditFilters=false;
    private List<JsonNode> rows=List.of();

    WorkflowWindow(Session actor,String base){
        this(actor,null,base,()->{});
    }

    WorkflowWindow(Session actor,UnifiedSocketClient socket,String base){
        this(actor,socket,base,()->{});
    }

    WorkflowWindow(Session actor,UnifiedSocketClient socket,String base,Runnable onDataChanged){
        super("Quy trình thực tập · "+actor.name());this.actor=actor;this.socket=socket;this.base=base.replaceAll("/$","");
        this.onDataChanged=onDataChanged==null?()->{}:onDataChanged;
        UiTheme.installGlobalDefaults();
        getContentPane().setBackground(UiTheme.BG_APP);
        UiTheme.styleCombo(mode);UiTheme.styleCombo(queueFilter);UiTheme.styleCombo(targets);UiTheme.styleCombo(actions);
        UiTheme.stylePrimaryButton(execute);UiTheme.styleSecondaryButton(refresh);UiTheme.styleSecondaryButton(upload);UiTheme.styleSecondaryButton(viewEvidence);UiTheme.styleSecondaryButton(exportBtn);UiTheme.styleSecondaryButton(trackingBtn);UiTheme.styleSecondaryButton(documentsBtn);
        UiTheme.styleSecondaryButton(backBtn);
        UiTheme.styleSecondaryButton(bellBtn);
        bellBtn.setVisible(socket!=null);
        backBtn.addActionListener(e->dispose());

        var topHeader=new JPanel(new BorderLayout(12,0));
        topHeader.setBackground(UiTheme.BG_HEADER);
        topHeader.setBorder(BorderFactory.createEmptyBorder(12,16,12,16));
        var titleBox=new JPanel(new FlowLayout(FlowLayout.LEFT,10,0));
        titleBox.setOpaque(false);
        titleBox.add(backBtn);
        titleBox.add(new JLabel(Icons.logo(28)));
        var winTitle=new JLabel("Quy trình & Bàn giao · "+actor.name());
        winTitle.setFont(UiTheme.FONT_SUBTITLE);winTitle.setForeground(Color.WHITE);
        titleBox.add(winTitle);
        topHeader.add(titleBox,BorderLayout.WEST);
        var badgeBox=new JPanel(new FlowLayout(FlowLayout.RIGHT,8,0));
        badgeBox.setOpaque(false);
        badgeBox.add(bellBtn);
        badgeBox.add(new PillBadge(actor.role(),vn.quanlythuctap.client.ui.UiTheme.Tone.INFO));
        badgeBox.add(stageBadge);
        topHeader.add(badgeBox,BorderLayout.EAST);

        JPanel row1=new JPanel(new FlowLayout(FlowLayout.LEFT,8,6));
        row1.setBackground(UiTheme.BG_CARD);
        for(var c:new JComponent[]{mode,queueFilter,targets,refresh})row1.add(c);
        JPanel row2=new JPanel(new FlowLayout(FlowLayout.LEFT,8,6));
        row2.setBackground(UiTheme.BG_CARD);
        row2.setBorder(BorderFactory.createMatteBorder(1,0,1,0,UiTheme.BORDER));
        for(var c:new JComponent[]{actions,execute,upload,viewEvidence,exportBtn,trackingBtn,documentsBtn})row2.add(c);
        var barWrap=new JPanel(new BorderLayout());
        barWrap.add(row1,BorderLayout.NORTH);
        barWrap.add(row2,BorderLayout.SOUTH);
        var northWrap=new JPanel(new BorderLayout());
        northWrap.add(topHeader,BorderLayout.NORTH);
        northWrap.add(barWrap,BorderLayout.SOUTH);
        add(northWrap,BorderLayout.NORTH);

        history.setEditable(false);history.setFont(UiTheme.FONT_BODY);history.setBackground(UiTheme.BG_CARD);
        history.setBorder(BorderFactory.createEmptyBorder(12,14,12,14));
        historyTimeline.setLayout(new BoxLayout(historyTimeline,BoxLayout.Y_AXIS));
        historyTimeline.setBackground(UiTheme.BG_APP);
        historyTimeline.setBorder(BorderFactory.createEmptyBorder(8,8,8,8));
        buildCreditPanel();
        buildBghDashboard();
        UiTheme.styleScroll(historyScroll);
        var historyCard=new RoundedPanel(new BorderLayout(0,UiTheme.SP_1),UiTheme.SP_2);
        var historyTitle=new JLabel("Lịch sử bàn giao & xử lý quy trình");
        historyTitle.setFont(UiTheme.FONT_SUBTITLE);historyTitle.setForeground(UiTheme.TEXT_PRIMARY);
        historyCard.add(historyTitle,BorderLayout.NORTH);
        historyCard.add(historyScroll,BorderLayout.CENTER);

        var topContainer=new JPanel(new BorderLayout(0,UiTheme.SP_1));
        topContainer.setOpaque(false);
        topContainer.add(creditPanel,BorderLayout.CENTER);
        topContainer.add(bghDashboard,BorderLayout.SOUTH);

        centerSplit=new JSplitPane(JSplitPane.VERTICAL_SPLIT,topContainer,historyCard);
        centerSplit.setResizeWeight(0.52);centerSplit.setOpaque(false);
        centerSplit.setBorder(BorderFactory.createEmptyBorder(12,16,12,16));
        add(centerSplit,BorderLayout.CENTER);

        message.setBackground(UiTheme.BG_CARD);message.setOpaque(true);
        message.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1,0,0,0,UiTheme.BORDER),
                BorderFactory.createEmptyBorder(8,16,8,16)));
        message.setForeground(UiTheme.TEXT_SECONDARY);
        add(message,BorderLayout.SOUTH);setSize(1240,760);setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        notifyPoller=new javax.swing.Timer(15_000,e->refreshNotifications());
        if(socket!=null)notifyPoller.start();
        addWindowListener(new java.awt.event.WindowAdapter(){@Override public void windowClosed(java.awt.event.WindowEvent e){notifyPoller.stop();}});
        bellBtn.addActionListener(e->openNotificationsDialog());
        queueFilter.addActionListener(e->populateTargets());
        refresh.addActionListener(e->load());mode.addActionListener(e->load());targets.addActionListener(e->select());execute.addActionListener(e->perform());upload.addActionListener(e->upload());viewEvidence.addActionListener(e->openEvidenceViewer());exportBtn.addActionListener(e->exportReport());exportBtn.setVisible(socket!=null);trackingBtn.addActionListener(e->{if(socket!=null)new TrackingWindow(actor,socket,()->{load();notifyDataChanged();}).setVisible(true);});trackingBtn.setVisible(socket!=null);documentsBtn.addActionListener(e->{if(socket!=null)DocumentClientMain.openForSession(actor,socket,mode.getSelectedIndex()==0?id():0L,()->{load();notifyDataChanged();});});documentsBtn.setVisible(socket!=null);load();
    }
    String collection(){return mode.getSelectedIndex()==0?"/api/quy-trinh/ho-so":mode.getSelectedIndex()==1?"/api/quy-trinh/so-bo":"/api/quy-trinh/dot";}
    long id(){return targets.getSelectedItem()==null?0:((Entry)targets.getSelectedItem()).id();}
    String resource(){return mode.getSelectedIndex()==1?"sinh-vien":mode.getSelectedIndex()==2?"dot":"ho-so";}
    void add(String code,String label){actions.addItem(new Action(code,label));}
    void load(){
        String path=collection();
        String socketAction=mode.getSelectedIndex()==0?"WF_CASES":mode.getSelectedIndex()==1?"WF_CANDIDATES":"WF_ROUNDS";
        work(()->socket!=null?socket.send(socketAction,actor.token(),null).payload():call("GET",path,null),data->{
            var list=new ArrayList<JsonNode>();data.forEach(list::add);rows=list;
            populateTargets();
            refreshCreditPanel();
            refreshBghDashboard();
            refreshNotifications();
            if(!isCreditPanelRole())message.setText("Sẵn sàng · Đã tải dữ liệu.");
        });
    }
    private final List<JsonNode> visibleRows=new ArrayList<>();
    private void populateTargets(){
        targets.removeAllItems();
        visibleRows.clear();
        boolean onlyTodo=queueFilter.getSelectedIndex()==1;
        for(var r:rows){
            if(onlyTodo&&availableActionsFor(r).isEmpty())continue;
            visibleRows.add(r);
            var d=r.has("dossier")?r.path("dossier"):r.has("student")?r.path("student"):r;
            targets.addItem(new Entry(d.has("studentId")&&!d.has("id")?d.path("studentId").asLong():d.path("id").asLong(),d.has("studentName")?d.path("studentCode").asText()+" · "+d.path("studentName").asText():d.has("fullName")?d.path("studentCode").asText()+" · "+d.path("fullName").asText():d.path("name").asText()));
        }
        select();
    }
    private List<Action> availableActionsFor(JsonNode row){
        var out=new ArrayList<Action>();
        String role=actor.role(),stage=row.path("process").path("values").path("stage").asText();
        var vals=row.path("process").path("values");
        if(mode.getSelectedIndex()==1){
            if(socket==null){
                if(role.equals("NHAN_VIEN_DAO_TAO")||role.equals("NHAN_VIEN_CTSV"))out.add(new Action("DE_XUAT","Đề xuất sinh viên"));
                if(role.contains("DAO_TAO")){out.add(new Action("SO_BO_DAO_TAO","Kiểm tra/duyệt học vụ"));out.add(new Action("BAN_GIAO_KHOA","Bàn giao Khoa"));}
                if(role.contains("CTSV"))out.add(new Action("SO_BO_CTSV","Kiểm tra/duyệt CTSV"));
                if(role.startsWith("PHO_PHONG"))out.add(new Action("XU_LY_NGOAI_LE_SO_BO","Xử lý ngoại lệ"));
                return out;
            }
            boolean proposed="true".equals(vals.path("proposed").asText());
            boolean transferred="true".equals(vals.path("transferred").asText());
            String daoTao=vals.path("DAO_TAO").asText("");
            String ctsv=vals.path("CTSV").asText("");
            if(!transferred){
                if(!proposed&&(role.equals("NHAN_VIEN_DAO_TAO")||role.equals("NHAN_VIEN_CTSV")))out.add(new Action("DE_XUAT","Đề xuất sinh viên"));
                if(proposed&&role.contains("DAO_TAO")&&(role.startsWith("PHO_PHONG_")?"CHO_PHE_DUYET_PHONG".equals(daoTao):daoTao.isBlank()||"CAN_BO_SUNG".equals(daoTao)))
                    out.add(new Action("SO_BO_DAO_TAO","Kiểm tra/duyệt học vụ"));
                if(proposed&&role.contains("CTSV")&&(role.startsWith("PHO_PHONG_")?"CHO_PHE_DUYET_PHONG".equals(ctsv):ctsv.isBlank()||"CAN_BO_SUNG".equals(ctsv)))
                    out.add(new Action("SO_BO_CTSV","Kiểm tra/duyệt CTSV"));
                if(role.startsWith("PHO_PHONG")&&stage.equals("CHO_XU_LY_NGOAI_LE"))out.add(new Action("XU_LY_NGOAI_LE_SO_BO","Xử lý ngoại lệ"));
                if(role.contains("DAO_TAO")&&"DAT".equals(daoTao)&&"DAT".equals(ctsv))out.add(new Action("BAN_GIAO_KHOA","Bàn giao Khoa"));
            }
        }else if(mode.getSelectedIndex()==2){
            if(socket==null){
                if(role.equals("GIAO_VU")){out.add(new Action("CAU_HINH_KE_HOACH","Cấu hình cấp trường"));out.add(new Action("GUI_DUYET_DOT","Gửi Trưởng khoa duyệt"));out.add(new Action("TRINH_BGH","Trình BGH"));out.add(new Action("KHAC_PHUC_KE_HOACH","Nộp khắc phục"));out.add(new Action("MO_DANG_KY","Mở đăng ký"));}
                if(role.equals("PHO_KHOA"))out.add(new Action("THAM_DINH_KE_HOACH","Rà soát kế hoạch"));
                if(role.equals("TRUONG_KHOA"))out.add(new Action("PHE_DUYET_DOT","Duyệt kế hoạch"));
                if(role.equals("BAN_GIAM_HIEU")){out.add(new Action("BGH_PHE_DUYET","BGH phê duyệt"));out.add(new Action("BGH_TRA_LAI","BGH trả lại"));}
                return out;
            }
            String rs=row.path("status").asText("");
            if(role.equals("GIAO_VU")){
                if("NHAP".equals(rs)){out.add(new Action("CAU_HINH_KE_HOACH","Cấu hình cấp trường"));out.add(new Action("GUI_DUYET_DOT","Gửi Trưởng khoa duyệt"));}
                if("CHO_PHE_DUYET".equals(rs))out.add(new Action("TRINH_BGH","Trình BGH"));
                if("TU_CHOI".equals(rs))out.add(new Action("KHAC_PHUC_KE_HOACH","Nộp khắc phục"));
                if("DA_PHE_DUYET".equals(rs))out.add(new Action("MO_DANG_KY","Mở đăng ký"));
            }
            if(role.equals("PHO_KHOA")&&("NHAP".equals(rs)||"CHO_PHE_DUYET".equals(rs)))out.add(new Action("THAM_DINH_KE_HOACH","Rà soát kế hoạch"));
            if(role.equals("TRUONG_KHOA")&&"CHO_PHE_DUYET".equals(rs))out.add(new Action("PHE_DUYET_DOT","Duyệt kế hoạch"));
            if(role.equals("BAN_GIAM_HIEU")&&"CHO_PHE_DUYET".equals(rs)){out.add(new Action("BGH_PHE_DUYET","BGH phê duyệt"));out.add(new Action("BGH_TRA_LAI","BGH trả lại"));}
        }else{
            String dossierStatus=row.path("dossier").path("status").asText("");
            if(Set.of("NHAN_VIEN_DAO_TAO","PHO_PHONG_DAO_TAO","GIAO_VU","TRUONG_KHOA","QUAN_TRI").contains(role)
                    &&Set.of("CHO_DUYET","CHO_GOI_DON_VI").contains(dossierStatus)){
                out.add(new Action("ASSIGN_ADVISOR","Phân công GVHD"));
            }
            if(role.equals("GIAO_VU")){
                if(stage.equals("GIAO_VU_VONG_1"))out.add(new Action("KIEM_TRA_VONG_1","Kiểm tra vòng 1"));
                if(stage.equals("GIAO_VU_VONG_2"))out.add(new Action("KIEM_TRA_VONG_2","Kiểm tra vòng 2"));
                if(dossierStatus.equals("CHO_TIEP_NHAN"))out.add(new Action("INTAKE","Tiếp nhận hồ sơ (chuyển đơn vị)"));
                if(Set.of("GIAO_VU_VONG_1","GIAO_VU_VONG_2","CHO_XAC_MINH").contains(stage))out.add(new Action("TRA_BO_SUNG","Trả bổ sung"));
                if(stage.equals("GIAO_VU_KIEM_TRA_CUOI_KY")){out.add(new Action("FINAL_CHECK","Kiểm tra cuối kỳ"));out.add(new Action("TRA_HO_SO_CUOI_KY","Trả hồ sơ cuối kỳ"));}
            }
            if((role.contains("DAO_TAO")||role.contains("CTSV"))&&Set.of("CHO_XAC_MINH","CHO_PHO_PHONG_DAO_TAO","CHO_PHO_PHONG_CTSV").contains(stage))out.add(new Action("VERIFY","Xác minh / duyệt xác nhận"));
            if(role.startsWith("PHO_PHONG")&&stage.equals("CHO_XU_LY_NGOAI_LE"))out.add(new Action("XU_LY_NGOAI_LE","Xử lý ngoại lệ"));
            if(role.equals("PHO_KHOA")){if(stage.equals("CHO_PHO_KHOA"))out.add(new Action("REVIEW","Thẩm định cho đi"));if(stage.equals("CHO_PHO_KHOA_KET_QUA"))out.add(new Action("FINAL_REVIEW","Thẩm định kết quả"));if(stage.equals("CHO_PHO_KHOA_DIEU_CHINH")){out.add(new Action("THAM_DINH_DIEU_CHINH","Thẩm định điều chỉnh"));out.add(new Action("TU_CHOI_DIEU_CHINH","Trả đề nghị"));}}
            if(role.equals("TRUONG_KHOA")){if(stage.equals("CHO_TRUONG_KHOA")){out.add(new Action("APPROVE","Duyệt cho đi"));out.add(new Action("REJECT","Từ chối cho đi"));}if(stage.equals("CHO_KHOA_PHE_DUYET_KET_QUA")){out.add(new Action("FINAL_APPROVE","Duyệt kết quả"));out.add(new Action("FINAL_RETURN","Trả kết quả"));}if(stage.equals("CHO_TRUONG_KHOA_DIEU_CHINH"))out.add(new Action("PHE_DUYET_DIEU_CHINH","Quyết định điều chỉnh"));if(row.path("dossier").path("status").asText().equals("CHO_GOI_DON_VI")){out.add(new Action("GIOI_THIEU_DON_VI","Giới thiệu đơn vị"));out.add(new Action("GIA_HAN_TIM_DON_VI","Gia hạn tìm đơn vị"));out.add(new Action("DUNG_HO_SO","Dừng hồ sơ"));}}
            if(role.equals("SINH_VIEN")&&Set.of("DANG_THUC_TAP","GIAO_VU_KIEM_TRA_CUOI_KY","CHO_BO_SUNG_CUOI_KY").contains(stage))out.add(new Action("REPORT","Nộp báo cáo"));
            if(role.equals("NGUOI_QUAN_LY_THUC_TAP")&&stage.equals("DANG_THUC_TAP"))out.add(new Action("TONG_HOP_DON_VI","Tổng hợp đánh giá"));
            if(Set.of("DON_VI_THUC_TAP","NGUOI_TIEP_NHAN","NGUOI_QUAN_LY_THUC_TAP").contains(role)&&dossierStatus.equals("DA_TIEP_NHAN")){
                out.add(new Action("UNIT_DECISION","Đơn vị phản hồi tiếp nhận"));
            }
            if(role.equals("DON_VI_THUC_TAP")&&stage.equals("CHO_DON_VI_XAC_NHAN")){out.add(new Action("UNIT_CONFIRM","Xác nhận hoàn thành"));out.add(new Action("TRA_LAI_TONG_HOP","Trả tổng hợp"));}
            if(Set.of("SINH_VIEN","GIAO_VU","NGUOI_QUAN_LY_THUC_TAP","NGUOI_HUONG_DAN","GIANG_VIEN_HUONG_DAN").contains(role)&&stage.equals("DANG_THUC_TAP"))out.add(new Action("DE_NGHI_DIEU_CHINH","Đề nghị điều chỉnh / sự cố"));
            if(role.contains("DAO_TAO")&&stage.equals("CHO_DAO_TAO_GHI_NHAN"))out.add(new Action("RECORD","Ghi nhận chính thức"));
            if(role.equals("BAN_GIAM_HIEU"))out.add(new Action("CHI_DAO_BGH","Chỉ đạo xử lý"));
        }
        return out;
    }
    void select(){
        actions.removeAllItems();int i=targets.getSelectedIndex();
        upload.setVisible(canUploadEvidence()&&id()!=0);
        viewEvidence.setVisible(id()!=0);
        if(i<0||i>=visibleRows.size()){
            String emptyMsg=queueFilter.getSelectedIndex()==1?"Không còn việc nào cần bạn xử lý ở mục này.":"Chưa chọn hồ sơ / sinh viên.";
            history.setText(emptyMsg);
            renderTimeline(List.of(),emptyMsg);
            stageBadge.setText(queueFilter.getSelectedIndex()==1?"Đã xong hết":"Chưa chọn");
            stageBadge.setTone(queueFilter.getSelectedIndex()==1?vn.quanlythuctap.client.ui.UiTheme.Tone.SUCCESS:vn.quanlythuctap.client.ui.UiTheme.Tone.NEUTRAL);
            actions.setVisible(false);execute.setVisible(false);execute.setEnabled(false);return;
        }
        var row=visibleRows.get(i);String stage=row.path("process").path("values").path("stage").asText();
        var avail=availableActionsFor(row);
        avail.forEach(actions::addItem);
        StringBuilder text=new StringBuilder(targets.getSelectedItem()+"\n"+stage+"\n");
        String waitingOn="";
        var transfers=row.path("process").path("transfers");
        var events=new ArrayList<JsonNode>();
        for(var event:transfers){
            events.add(event);
            text.append("\n").append(event.path("at").asText()).append(" · ").append(event.path("senderName").asText()).append(" → ");
            var recips=new StringBuilder();
            for(var r:event.path("recipients")){text.append(r.path("name").asText()).append("; ");if(recips.length()>0)recips.append(", ");recips.append(r.path("role").asText());}
            waitingOn=recips.toString();
            text.append("\n").append(event.path("note").asText());
        }
        history.setText(text.toString());history.setCaretPosition(0);
        renderTimeline(events,null);
        String fallbackStatus=mode.getSelectedIndex()==2?row.path("status").asText("Sẵn sàng"):row.path("dossier").path("status").asText("Sẵn sàng");
        String badgeText=avail.isEmpty()&&!waitingOn.isBlank()?"Đang chờ: "+waitingOn:(stage.isBlank()?fallbackStatus:stage);
        stageBadge.setText(badgeText);stageBadge.setTone(avail.isEmpty()&&!waitingOn.isBlank()?vn.quanlythuctap.client.ui.UiTheme.Tone.WARNING:UiTheme.toneOf(badgeText));
        boolean hasActions=actions.getItemCount()>0;
        actions.setVisible(hasActions);
        execute.setVisible(hasActions);
        execute.setEnabled(hasActions);
    }
    void perform(){var action=(Action)actions.getSelectedItem();if(action==null)return;long targetId=id();String collection=collection();
        if("ASSIGN_ADVISOR".equals(action.code())){performAssignAdvisor(targetId);return;}
        if("INTAKE".equals(action.code())){performIntake(targetId);return;}
        if("UNIT_DECISION".equals(action.code())){performUnitDecision(targetId);return;}
        work(()->{
            var data=new ArrayList<JsonNode>();
            if(targetId>0){
                JsonNode evNode=socket!=null?socket.send("EVIDENCE_LIST",actor.token(),Map.of("resource",resource(),"id",targetId)).payload():call("GET","/api/minh-chung/"+resource()+"/"+targetId,null);
                evNode.forEach(data::add);
            }
            return data;
        },assets->{
            JTextArea note=new JTextArea(4,40);var deadline=new vn.quanlythuctap.client.ui.DatePickerField();JComboBox<String> evidence=new JComboBox<>();evidence.addItem("Chọn minh chứng");assets.forEach(a->evidence.addItem(a.path("filename").asText()+" · bản "+a.path("version").asInt()));
            String[] results=action.code().equals("DE_NGHI_DIEU_CHINH")?new String[]{"DOI_DON_VI","DOI_PHU_TRACH","GIA_HAN","TAM_DUNG","TIEP_TUC","BIEN_BAN"}:action.code().contains("NGOAI_LE")?new String[]{"KIEM_TRA_LAI","KHONG_DAT"}:new String[]{"DAT","CAN_BO_SUNG","KHONG_DAT","CHO_NGOAI_LE"};
            JComboBox<String> result=new JComboBox<>(results);JCheckBox school=new JCheckBox("Quy chế yêu cầu BGH phê duyệt");
            String[] keys=action.code().equals("KIEM_TRA_VONG_1")?new String[]{"DON_DANG_KY","MINH_CHUNG"}:action.code().equals("KIEM_TRA_VONG_2")?new String[]{"DON_VI","VI_TRI","MO_TA","THOI_GIAN","NGUOI_HUONG_DAN","DIEU_KIEN"}:new String[]{"BAO_CAO","NHAT_KY","PHIEU_NHAN_XET","PHIEU_DIEM","XAC_NHAN_DON_VI","DE_CUONG"};
            JList<String> checks=new JList<>(keys);JTextField unit=new JTextField(),manager=new JTextField(),instructor=new JTextField();
            JPanel form=new JPanel();form.setOpaque(false);form.setLayout(new BoxLayout(form,BoxLayout.Y_AXIS));
            note.setLineWrap(true);note.setWrapStyleWord(true);
            UiTheme.styleCombo(evidence);UiTheme.styleCombo(result);
            form.add(new LabeledField("Căn cứ / ý kiến",new JScrollPane(note)));
            form.add(Box.createVerticalStrut(8));
            var evRow=new JPanel(new BorderLayout(8,0));evRow.setOpaque(false);
            var evActions=new JPanel(new FlowLayout(FlowLayout.RIGHT,6,0));evActions.setOpaque(false);
            var inlineView=new JButton("Xem tệp");
            UiTheme.styleSecondaryButton(inlineView);
            inlineView.addActionListener(ev->{
                int sel=evidence.getSelectedIndex();
                if(sel>0&&sel-1<assets.size()){
                    var chosen=assets.get(sel-1);
                    EvidenceViewerDialog.openDirect(evRow,socket,actor.token(),base,resource(),targetId,chosen.path("id").asText(),chosen.path("filename").asText());
                }else{
                    EvidenceViewerDialog.showDialog(evRow,socket,actor.token(),base,resource(),targetId,targets.getSelectedItem()==null?"":targets.getSelectedItem().toString());
                }
            });
            evActions.add(inlineView);
            if(canUploadEvidence()){
                var inlineUpload=new JButton("Tải tệp lên...");
                UiTheme.styleSecondaryButton(inlineUpload);
                inlineUpload.addActionListener(ev->{
                    var uploaded=uploadEvidenceInteractive(evRow,resource(),targetId,defaultEvidenceCategory(action.code()));
                    if(uploaded!=null){
                        assets.add(uploaded);
                        evidence.addItem(uploaded.path("filename").asText()+" · bản "+uploaded.path("version").asInt());
                        evidence.setSelectedIndex(evidence.getItemCount()-1);
                        message.setText("Đã tải minh chứng: "+uploaded.path("filename").asText());
                        notifyDataChanged();
                    }
                });
                evActions.add(inlineUpload);
            }
            evRow.add(evidence,BorderLayout.CENTER);
            evRow.add(evActions,BorderLayout.EAST);
            form.add(new LabeledField(canUploadEvidence()?"Minh chứng (chọn tệp để xem hoặc bấm Tải tệp lên)":"Minh chứng (chọn tệp rồi bấm Xem tệp)",evRow));
            form.add(Box.createVerticalStrut(8));
            form.add(new LabeledField("Kết luận / đề nghị",result));
            form.add(Box.createVerticalStrut(8));
            form.add(new LabeledField("Thời hạn",deadline));
            if(action.code().equals("PHE_DUYET_DIEU_CHINH")||action.code().equals("GIOI_THIEU_DON_VI")){
                form.add(Box.createVerticalStrut(8));form.add(new LabeledField("Đơn vị mới (mã danh mục)",unit));
                form.add(Box.createVerticalStrut(8));form.add(new LabeledField("Quản lý mới (mã tài khoản)",manager));
                form.add(Box.createVerticalStrut(8));form.add(new LabeledField("Hướng dẫn mới (mã tài khoản)",instructor));
            }
            if(action.code().equals("CAU_HINH_KE_HOACH"))form.add(school);
            if(action.code().startsWith("KIEM_TRA")||action.code().equals("FINAL_CHECK")){
                form.add(Box.createVerticalStrut(8));
                checks.setVisibleRowCount(keys.length);
                var chkScroll=new JScrollPane(checks);UiTheme.styleScroll(chkScroll);
                chkScroll.setPreferredSize(new Dimension(480,Math.max(70,keys.length*24+12)));
                form.add(new LabeledField("Chọn đủ các mục đã kiểm tra (Ctrl chọn nhiều / Ctrl+A chọn hết)",chkScroll));
            }
            var formScroll=new JScrollPane(form);formScroll.setBorder(null);formScroll.setPreferredSize(new Dimension(560,470));
            if(!UiDialog.form(this,action.label(),formScroll,"Xác nhận thực hiện"))return;
            if(note.getText().isBlank()){UiDialog.warn(this,"Thiếu thông tin","Cần ghi căn cứ xử lý.");return;}
            Map<String,Object> body=new LinkedHashMap<>();body.put("action",action.code());body.put("note",note.getText());body.put("evidence",evidence.getSelectedIndex()>0?"asset:"+assets.get(evidence.getSelectedIndex()-1).path("id").asText():"Hồ sơ kế hoạch");body.put("result",result.getSelectedItem());body.put("deadline",deadline.getDate()==null?null:deadline.getIsoDate());body.put("checklist",checks.getSelectedValuesList());body.put("data",Map.of("organisationId",unit.getText(),"managerId",manager.getText(),"instructorId",instructor.getText(),"requiresBGH",Boolean.toString(school.isSelected())));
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
                    sockPayload.put("dossierId",targetId);
                    sockPayload.put("passed",result.getSelectedItem().equals("DAT"));
                    sockPayload.put("reason",note.getText());
                    sockPayload.put("evidence",body.get("evidence"));
                    sockPayload.put("result",result.getSelectedItem());
                    sockPayload.put("deadline",body.get("deadline"));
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
            work(()->socket!=null?socket.send(sockAction,actor.token(),sockPayload).payload():call(finalPath.endsWith("/status")?"PUT":"POST",finalPath,payload),r->{message.setText("Đã lưu và bàn giao.");load();notifyDataChanged();});
        });
    }
    private void performAssignAdvisor(long dossierId){
        if(socket==null)return;
        work(()->socket.send("WF_ADVISORS",actor.token(),Map.of()).payload(),arr->{
            var combo=new JComboBox<Entry>();
            for(var a:arr){
                combo.addItem(new Entry(a.path("accountId").asLong(),a.path("fullName").asText()+" ("+a.path("username").asText()+")"));
            }
            if(combo.getItemCount()==0){UiDialog.warn(this,"Không có GVHD","Chưa có tài khoản giảng viên hướng dẫn hoạt động.");return;}
            UiTheme.styleCombo(combo);
            if(!UiDialog.form(this,"Phân công giảng viên hướng dẫn",new LabeledField("Giảng viên hướng dẫn",combo),"Phân công"))return;
            var chosen=(Entry)combo.getSelectedItem();
            if(chosen==null)return;
            work(()->socket.send("WF_DOSSIER_ASSIGN_ADVISOR",actor.token(),Map.of("dossierId",dossierId,"advisorAccountId",chosen.id())).payload(),
                    r->{message.setText("Đã phân công giảng viên hướng dẫn.");load();notifyDataChanged();});
        });
    }

    private void performIntake(long dossierId){
        if(socket==null)return;
        if(!UiDialog.confirm(this,"Tiếp nhận hồ sơ","Xác nhận tiếp nhận hồ sơ #"+dossierId+" và chuyển sang đơn vị thực tập?","Xác nhận tiếp nhận",false))return;
        work(()->socket.send("WF_DOSSIER_INTAKE",actor.token(),Map.of("dossierId",dossierId)).payload(),
                r->{message.setText("Đã xác nhận tiếp nhận hồ sơ.");load();notifyDataChanged();});
    }

    private void performUnitDecision(long dossierId){
        if(socket==null)return;
        work(()->socket.send("WF_UNIT_CONTACTS",actor.token(),Map.of("dossierId",dossierId)).payload(),arr->{
            var decisionBox=new JComboBox<>(new String[]{"Chấp nhận tiếp nhận","Từ chối tiếp nhận"});
            var managerBox=new JComboBox<Entry>();
            var instructorBox=new JComboBox<Entry>();
            for(var c:arr){
                var entry=new Entry(c.path("accountId").asLong(),c.path("fullName").asText()+" ("+c.path("role").asText()+")");
                String r=c.path("role").asText();
                if("NGUOI_QUAN_LY_THUC_TAP".equals(r))managerBox.addItem(entry);
                if("NGUOI_HUONG_DAN".equals(r))instructorBox.addItem(entry);
            }
            if(managerBox.getItemCount()==0||instructorBox.getItemCount()==0){
                for(var c:arr){
                    var entry=new Entry(c.path("accountId").asLong(),c.path("fullName").asText()+" ("+c.path("role").asText()+")");
                    if(managerBox.getItemCount()==0)managerBox.addItem(entry);
                    if(instructorBox.getItemCount()==0)instructorBox.addItem(entry);
                }
            }
            var startDate=new JTextField(java.time.LocalDate.now().toString());
            var endDate=new JTextField(java.time.LocalDate.now().plusMonths(2).toString());
            var location=new JTextField("Bộ phận kỹ thuật");
            var rules=new JTextArea("Tuân thủ nội quy, giờ làm việc và an toàn lao động.",3,36);
            var reason=new JTextArea("Đơn vị đồng ý tiếp nhận sinh viên.",3,36);
            rules.setLineWrap(true);rules.setWrapStyleWord(true);
            reason.setLineWrap(true);reason.setWrapStyleWord(true);
            UiTheme.styleCombo(decisionBox);UiTheme.styleCombo(managerBox);UiTheme.styleCombo(instructorBox);
            UiTheme.styleInput(startDate);UiTheme.styleInput(endDate);UiTheme.styleInput(location);
            var form=new JPanel();form.setOpaque(false);form.setLayout(new BoxLayout(form,BoxLayout.Y_AXIS));
            form.add(new LabeledField("Quyết định của đơn vị",decisionBox));
            form.add(Box.createVerticalStrut(6));form.add(new LabeledField("Quản lý thực tập",managerBox));
            form.add(Box.createVerticalStrut(6));form.add(new LabeledField("Người hướng dẫn trực tiếp",instructorBox));
            form.add(Box.createVerticalStrut(6));form.add(new LabeledField("Ngày bắt đầu (yyyy-MM-dd)",startDate));
            form.add(Box.createVerticalStrut(6));form.add(new LabeledField("Ngày kết thúc (yyyy-MM-dd)",endDate));
            form.add(Box.createVerticalStrut(6));form.add(new LabeledField("Địa điểm thực tập",location));
            form.add(Box.createVerticalStrut(6));form.add(new LabeledField("Nội quy / quy định",new JScrollPane(rules)));
            form.add(Box.createVerticalStrut(6));form.add(new LabeledField("Ghi chú / Lý do",new JScrollPane(reason)));
            var scroll=new JScrollPane(form);scroll.setBorder(null);scroll.setPreferredSize(new Dimension(480,460));
            if(!UiDialog.form(this,"Đơn vị phản hồi tiếp nhận",scroll,"Gửi phản hồi"))return;
            boolean accepted=decisionBox.getSelectedIndex()==0;
            var payload=new LinkedHashMap<String,Object>();
            payload.put("dossierId",dossierId);
            payload.put("accepted",accepted);
            payload.put("reason",reason.getText().trim());
            if(accepted){
                var m=(Entry)managerBox.getSelectedItem();
                var ins=(Entry)instructorBox.getSelectedItem();
                if(m!=null)payload.put("managerAccountId",m.id());
                if(ins!=null)payload.put("instructorAccountId",ins.id());
                payload.put("startDate",startDate.getText().trim());
                payload.put("endDate",endDate.getText().trim());
                payload.put("location",location.getText().trim());
                payload.put("rules",rules.getText().trim());
            }
            work(()->socket.send("WF_DOSSIER_UNIT_DECISION",actor.token(),payload).payload(),
                    r->{message.setText(r.path("message").asText("Đã gửi phản hồi đơn vị."));load();notifyDataChanged();});
        });
    }

    void exportReport(){
        if(socket==null)return;
        String[] types=id()>0&&mode.getSelectedIndex()==0?new String[]{"DOSSIERS - Danh sách hồ sơ","HANDOFF - Biên bản bàn giao HS #"+id()}:new String[]{"DOSSIERS - Danh sách hồ sơ"};
        String chosenType=(String)JOptionPane.showInputDialog(this,"Chọn loại báo cáo","Xuất báo cáo",JOptionPane.QUESTION_MESSAGE,null,types,types[0]);
        if(chosenType==null)return;
        String format=(String)JOptionPane.showInputDialog(this,"Chọn định dạng","Xuất báo cáo",JOptionPane.QUESTION_MESSAGE,null,new String[]{"PDF","XLSX"},"PDF");
        if(format==null)return;
        String reportType=chosenType.startsWith("HANDOFF")?"HANDOFF":"DOSSIERS";
        Long dossierId="HANDOFF".equals(reportType)?id():null;
        work(()->ReportExportHelper.exportAndSave(this,socket,actor.token(),reportType,format,null,dossierId),
                saved->message.setText(saved==null?"Đã hủy xuất báo cáo.":"Đã xuất báo cáo: "+saved.getFileName()));
    }
    private boolean canUploadEvidence(){
        return !Set.of("BAN_GIAM_HIEU","HANH_CHINH","PHO_KHOA","TRUONG_KHOA").contains(actor.role());
    }
    private String defaultEvidenceCategory(String actionCode){
        if("SO_BO_DAO_TAO".equals(actionCode)||actor.role().contains("DAO_TAO"))return "HOC_VU";
        if("SO_BO_CTSV".equals(actionCode)||actor.role().contains("CTSV"))return "CTSV";
        if("REPORT".equals(actionCode))return "BAO_CAO";
        if(actor.role().contains("DON_VI")||actor.role().contains("QUAN_LY"))return "XAC_NHAN_DON_VI";
        return "PHU_LUC";
    }
    private JsonNode uploadEvidenceInteractive(Component parent,String res,long targetId,String defaultCat){
        JFileChooser chooser=new JFileChooser();
        chooser.setDialogTitle("Chọn tệp minh chứng (.pdf, .png, .jpg, .docx, .xlsx, .txt, .csv, .zip)");
        if(chooser.showOpenDialog(parent)!=JFileChooser.APPROVE_OPTION)return null;
        String[] cats=new String[]{"HOC_VU","CTSV","BAO_CAO","XAC_NHAN_DON_VI","BIEN_BAN","PHU_LUC","SAN_PHAM"};
        String category=(String)JOptionPane.showInputDialog(parent,"Loại minh chứng","Tải tệp minh chứng",JOptionPane.QUESTION_MESSAGE,null,cats,defaultCat);
        if(category==null)return null;
        Path file=chooser.getSelectedFile().toPath();
        try{
            return uploadEvidenceSync(res,targetId,file,category);
        }catch(Exception ex){
            String friendly=vn.quanlythuctap.client.ui.SwingErrorMessages.toFriendlyMessage(ex.getCause()==null?ex:ex.getCause());
            UiDialog.error(this,"Không tải được minh chứng",friendly);
            return null;
        }
    }
    private JsonNode uploadEvidenceSync(String res,long targetId,Path file,String category)throws Exception{
        if(socket!=null){
            return vn.quanlythuctap.api.socket.UnifiedEvidenceClient.uploadFile(socket,actor.token(),res,targetId,file,category);
        }
        String endpoint="/api/minh-chung/"+res+"/"+targetId;
        String boundary="SwingEvidence"+System.nanoTime();
        byte[] head=("--"+boundary+"\r\nContent-Disposition: form-data; name=\"category\"\r\n\r\n"+category+"\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"file\"; filename=\""+file.getFileName().toString().replace("\"","")+"\"\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8);
        byte[] tail=("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8);
        var req=HttpRequest.newBuilder(URI.create(base+endpoint)).header("Authorization","Bearer "+actor.token()).header("Content-Type","multipart/form-data; boundary="+boundary).POST(HttpRequest.BodyPublishers.concat(HttpRequest.BodyPublishers.ofByteArray(head),HttpRequest.BodyPublishers.ofFile(file),HttpRequest.BodyPublishers.ofByteArray(tail))).build();
        var response=http.send(req,HttpResponse.BodyHandlers.ofString());
        JsonNode parsed=json.readTree(response.body());
        if(response.statusCode()!=200)throw new Exception(parsed.path("message").asText("Không tải được minh chứng"));
        return parsed;
    }
    void upload(){if(!canUploadEvidence()||id()==0)return;JFileChooser chooser=new JFileChooser();chooser.setDialogTitle("Chọn tệp minh chứng (.pdf, .png, .jpg, .docx, .xlsx, .txt, .csv, .zip)");if(chooser.showOpenDialog(this)!=JFileChooser.APPROVE_OPTION)return;String category=(String)JOptionPane.showInputDialog(this,"Loại minh chứng","Tải tệp",JOptionPane.QUESTION_MESSAGE,null,new String[]{"HOC_VU","CTSV","BAO_CAO","XAC_NHAN_DON_VI","BIEN_BAN","PHU_LUC","SAN_PHAM"},defaultEvidenceCategory(""));if(category==null)return;String res=resource();long targetId=id();Path file=chooser.getSelectedFile().toPath();
        work(()->uploadEvidenceSync(res,targetId,file,category),r->{message.setText("Đã lưu tệp minh chứng: "+r.path("filename").asText()+" · bản "+r.path("version").asInt());notifyDataChanged();});
    }
    void openEvidenceViewer(){
        long targetId=id();
        if(targetId==0)return;
        String label=targets.getSelectedItem()==null?"":targets.getSelectedItem().toString();
        EvidenceViewerDialog.showDialog(this,socket,actor.token(),base,resource(),targetId,label);
    }
    JsonNode call(String method,String path,Object body)throws Exception{var builder=HttpRequest.newBuilder(URI.create(base+path)).header("Authorization","Bearer "+actor.token());if(body!=null)builder.header("Content-Type","application/json");var response=http.send(builder.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());var data=json.readTree(response.body());if(response.statusCode()>=400)throw new Exception(data.path("message").asText("Không thực hiện được yêu cầu"));return data;}
    <T>void work(java.util.concurrent.Callable<T> task,java.util.function.Consumer<T> success){message.setText("Đang xử lý…");execute.setEnabled(false);new SwingWorker<T,Void>(){protected T doInBackground()throws Exception{return task.call();}protected void done(){try{success.accept(get());}catch(Exception e){String friendly=vn.quanlythuctap.client.ui.SwingErrorMessages.toFriendlyMessage(e.getCause()==null?e:e.getCause());UiDialog.error(WorkflowWindow.this,"Không thực hiện được",friendly);message.setText(friendly);}finally{execute.setEnabled(actions.getItemCount()>0);}}}.execute();}

    private void notifyDataChanged(){onDataChanged.run();}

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
        creditTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        int[] widths={0,105,165,175,75,110,115,135,145,150,145};
        for(int c=0;c<widths.length;c++){
            var col=creditTable.getColumnModel().getColumn(c);
            col.setPreferredWidth(widths[c]);
            if(c==0){col.setMinWidth(0);col.setMaxWidth(0);}
            else{col.setMinWidth(Math.min(widths[c],70));}
        }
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
            message.setText("Sẵn sàng · Đã tải danh sách tín chỉ theo lớp.");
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
        if(selMajor==null||"Tất cả".equals(selMajor)){UiDialog.warn(this,"Thiếu ngành","Chọn một ngành cụ thể để cấu hình ngưỡng tín chỉ.");return;}
        int req;try{req=Integer.parseInt(thresholdInput.getText().trim());}catch(NumberFormatException e){UiDialog.warn(this,"Giá trị không hợp lệ","Ngưỡng tín chỉ phải là số nguyên dương.");return;}
        work(()->socket.send("WF_CREDIT_THRESHOLD_SAVE",actor.token(),Map.of("major",selMajor,"requiredCredits",req)).payload(),r->{message.setText("Đã lưu ngưỡng tín chỉ cho ngành "+selMajor+".");refreshCreditPanel();notifyDataChanged();});
    }
    private void saveCredits(){
        if(creditTable.isEditing())creditTable.getCellEditor().stopCellEditing();
        int row=creditTable.getSelectedRow();
        if(row<0){UiDialog.warn(this,"Chưa chọn sinh viên","Chọn một dòng sinh viên trong bảng để lưu tín chỉ.");return;}
        long sid=((Number)creditModel.getValueAt(row,0)).longValue();
        String raw=Objects.toString(creditModel.getValueAt(row,5),"").trim();
        Map<String,Object> payload=new LinkedHashMap<>();payload.put("studentId",sid);payload.put("credits",raw.isEmpty()?null:raw);payload.put("note","Nhập thủ công theo lớp");
        work(()->socket.send("WF_CREDIT_SAVE",actor.token(),payload).payload(),r->{message.setText("Đã lưu số tín chỉ và đối chiếu tự động.");refreshCreditPanel();notifyDataChanged();});
    }
    private void verifyCredits(boolean approved){
        int row=creditTable.getSelectedRow();
        if(row<0){UiDialog.warn(this,"Chưa chọn sinh viên","Chọn một sinh viên để xác minh tín chỉ.");return;}
        long sid=((Number)creditModel.getValueAt(row,0)).longValue();
        String reason="Đã đối chiếu hồ sơ gốc";
        if(!approved){
            var area=new JTextArea(3,32);area.setLineWrap(true);area.setWrapStyleWord(true);
            if(!UiDialog.form(this,"Trả lại kết quả tín chỉ",new LabeledField("Lý do trả lại",new JScrollPane(area)),"Xác nhận trả lại"))return;
            reason=area.getText().trim();
            if(reason.isBlank()){UiDialog.warn(this,"Thiếu lý do","Cần nhập lý do khi trả lại kết quả tín chỉ.");return;}
        }
        String finalReason=reason;
        work(()->socket.send("WF_CREDIT_VERIFY",actor.token(),Map.of("studentId",sid,"approved",approved,"reason",finalReason)).payload(),r->{message.setText(approved?"Đã xác minh đạt tín chỉ.":"Đã trả lại kết quả tín chỉ.");refreshCreditPanel();notifyDataChanged();});
    }
    private void proposeQualifiedCredits(){
        var ids=new ArrayList<Long>();
        for(int i=0;i<creditModel.getRowCount();i++){
            if("DAT".equals(creditModel.getValueAt(i,7))&&"DA_XAC_MINH".equals(creditModel.getValueAt(i,8))){
                ids.add(((Number)creditModel.getValueAt(i,0)).longValue());
            }
        }
        if(ids.isEmpty()){UiDialog.warn(this,"Chưa có sinh viên đạt","Chưa có sinh viên nào đạt và được Phó phòng xác minh tín chỉ.");return;}
        work(()->socket.send("WF_CREDIT_PROPOSE",actor.token(),Map.of("studentIds",ids,"note","Đề xuất xét sơ bộ từ đối soát tín chỉ theo lớp")).payload(),r->{message.setText("Đã gửi đề xuất xét sơ bộ cho "+ids.size()+" sinh viên đạt.");load();notifyDataChanged();});
    }
    private void showCreditHistory(){
        int row=creditTable.getSelectedRow();
        if(row<0){UiDialog.warn(this,"Chưa chọn sinh viên","Chọn sinh viên để xem lịch sử tín chỉ.");return;}
        long sid=((Number)creditModel.getValueAt(row,0)).longValue();
        work(()->socket.send("WF_CREDIT_HISTORY",actor.token(),Map.of("studentId",sid)).payload(),arr->{
            var sb=new StringBuilder();
            arr.forEach(h->sb.append(h.path("at").asText()).append(" · ").append(h.path("actorName").asText())
                    .append(" · ").append(h.path("action").asText()).append(" (")
                    .append(h.path("oldCredits").isNull()?"-":h.path("oldCredits").asText()).append(" → ")
                    .append(h.path("newCredits").isNull()?"-":h.path("newCredits").asText()).append(") · ")
                    .append(h.path("result").asText()).append(" / ").append(h.path("verificationStatus").asText())
                    .append(h.path("note").asText().isBlank()?"":" · "+h.path("note").asText()).append("\n"));
            UiDialog.info(this,"Lịch sử tín chỉ",sb.length()==0?"Chưa có lịch sử thay đổi.":sb.toString());
        });
    }
    private void buildBghDashboard(){
        String[] kpiTitles={"Đăng ký","Đủ điều kiện","Đã duyệt","Đang thực tập","Hoàn thành","Tồn đọng"};
        var kpiRow=new JPanel(new GridLayout(1,6,UiTheme.SP_1,0));kpiRow.setOpaque(false);
        for(int i=0;i<6;i++){
            var card=new RoundedPanel(new BorderLayout(0,4),UiTheme.SP_1+2);
            var lbl=new JLabel(kpiTitles[i].toUpperCase());lbl.setFont(vn.quanlythuctap.client.ui.UiTheme.FONT_CAPTION);lbl.setForeground(UiTheme.TEXT_MUTED);
            var val=new JLabel("0");val.setFont(UiTheme.FONT_TITLE);val.setForeground(i==5?UiTheme.WARNING:UiTheme.PRIMARY);
            bghCounts[i]=val;card.add(lbl,BorderLayout.NORTH);card.add(val,BorderLayout.CENTER);kpiRow.add(card);
        }
        var title=new JLabel("Tổng quan điều hành thực tập (theo WF_CASES)");title.setFont(UiTheme.FONT_SUBTITLE);title.setForeground(UiTheme.TEXT_PRIMARY);
        bghDashboard.add(title,BorderLayout.NORTH);
        bghDashboard.add(kpiRow,BorderLayout.CENTER);
        bghDashboard.add(bghChart,BorderLayout.SOUTH);
        bghDashboard.setVisible(false);
    }
    private void refreshBghDashboard(){
        boolean show="BAN_GIAM_HIEU".equals(actor.role())&&mode.getSelectedIndex()==0;
        bghDashboard.setVisible(show);
        if(!show){if(!isCreditPanelRole())centerSplit.setDividerLocation(0);return;}
        int total=rows.size(),eligible=0,approved=0,active=0,done=0,pending=0;
        var byStage=new LinkedHashMap<String,Integer>();
        for(var r:rows){
            String st=r.path("dossier").path("status").asText("");
            String stage=r.path("process").path("values").path("stage").asText("");
            String key=stage.isBlank()?st:stage;
            byStage.merge(key,1,Integer::sum);
            if(!"KHONG_DU_DIEU_KIEN".equals(stage))eligible++;
            if(Set.of("CHO_TIEP_NHAN","DA_TIEP_NHAN","DANG_THUC_TAP","HOAN_THANH").contains(st))approved++;
            if("DANG_THUC_TAP".equals(st))active++;
            if("HOAN_THANH".equals(st)||"DA_GHI_NHAN".equals(stage))done++;
            if(stage.startsWith("CHO_"))pending++;
        }
        int[] vals={total,eligible,approved,active,done,pending};
        for(int i=0;i<6;i++)bghCounts[i].setText(String.valueOf(vals[i]));
        bghChart.setData(byStage);
        centerSplit.setDividerLocation(340);
    }
    private void refreshNotifications(){
        if(socket==null)return;
        new SwingWorker<JsonNode,Void>(){
            @Override protected JsonNode doInBackground()throws Exception{return socket.send("NOTIFICATIONS_LIST",actor.token(),null).payload();}
            @Override protected void done(){try{
                var res=get();int unread=res.path("unreadCount").asInt(0);
                bellBtn.setText("Thông báo ("+unread+")");
                bellBtn.setForeground(unread>0?UiTheme.WARNING:UiTheme.TEXT_PRIMARY);
            }catch(Exception ignored){}}
        }.execute();
    }
    private void openNotificationsDialog(){
        if(socket==null)return;
        work(()->socket.send("NOTIFICATIONS_LIST",actor.token(),null).payload(),res->{
            var items=new ArrayList<UiDialog.NotificationItem>();
            for(var item:res.path("items")){
                items.add(new UiDialog.NotificationItem(
                        item.path("title").asText(),
                        item.path("message").asText(),
                        formatTime(item.path("createdAt").asText()),
                        item.path("read").asBoolean()));
            }
            UiDialog.notifications(this,"Thông báo bàn giao",items);
            if(res.path("unreadCount").asInt(0)>0){
                work(()->socket.send("NOTIFICATIONS_READ",actor.token(),Map.of()).payload(),r->refreshNotifications());
            }
        });
    }
    private void renderTimeline(List<JsonNode> events,String emptyMsg){
        historyTimeline.removeAll();
        if(events.isEmpty()){
            var card=new RoundedPanel(new BorderLayout(),UiTheme.SP_2);
            var lbl=new JLabel(emptyMsg!=null?emptyMsg:"Chưa có lịch sử bàn giao cho mục này.");
            lbl.setForeground(UiTheme.TEXT_MUTED);lbl.setFont(UiTheme.FONT_BODY);
            card.add(lbl,BorderLayout.CENTER);
            card.setAlignmentX(Component.LEFT_ALIGNMENT);
            historyTimeline.add(card);
        }else{
            for(int idx=events.size()-1;idx>=0;idx--){
                var ev=events.get(idx);
                var card=new RoundedPanel(new BorderLayout(0,6),UiTheme.SP_2);
                if(idx==events.size()-1)card.fill(new Color(239,246,255));
                var top=new JPanel(new BorderLayout(8,0));top.setOpaque(false);
                var recips=new StringBuilder();
                for(var r:ev.path("recipients")){if(recips.length()>0)recips.append(", ");recips.append(r.path("name").asText());}
                var who=new JLabel(ev.path("senderName").asText()+"  \u2192  "+recips);
                who.setFont(UiTheme.FONT_BOLD);who.setForeground(UiTheme.TEXT_PRIMARY);
                who.setIcon(idx==events.size()-1?Icons.checkCircle(16,UiTheme.PRIMARY):Icons.dot(10,UiTheme.TEXT_MUTED));
                who.setIconTextGap(8);
                var timeLbl=new JLabel(formatTime(ev.path("at").asText()));
                timeLbl.setFont(UiTheme.FONT_SMALL);timeLbl.setForeground(UiTheme.TEXT_MUTED);
                top.add(who,BorderLayout.CENTER);top.add(timeLbl,BorderLayout.EAST);
                String noteText=ev.path("note").asText("");
                var note=new JLabel("<html><body style='width:580px'>"+(noteText.isBlank()?"Đã chuyển bước xử lý.":noteText.replace("&","&amp;").replace("<","&lt;"))+"</body></html>");
                note.setFont(UiTheme.FONT_BODY);note.setForeground(UiTheme.TEXT_SECONDARY);
                card.add(top,BorderLayout.NORTH);card.add(note,BorderLayout.CENTER);
                String evUuid=EvidenceViewerDialog.extractUuid(ev.path("evidence").asText(""));
                if(evUuid!=null&&id()!=0){
                    String curRes=resource();long curId=id();
                    var openFileBtn=new JButton("Mở minh chứng");
                    UiTheme.styleSecondaryButton(openFileBtn);
                    openFileBtn.addActionListener(ae->EvidenceViewerDialog.openDirect(WorkflowWindow.this,socket,actor.token(),base,curRes,curId,evUuid,null));
                    var btnWrap=new JPanel(new FlowLayout(FlowLayout.RIGHT,0,0));btnWrap.setOpaque(false);
                    btnWrap.add(openFileBtn);
                    card.add(btnWrap,BorderLayout.EAST);
                }
                card.setAlignmentX(Component.LEFT_ALIGNMENT);
                card.setMaximumSize(new Dimension(Integer.MAX_VALUE,115));
                historyTimeline.add(card);
                historyTimeline.add(Box.createVerticalStrut(6));
            }
        }
        historyTimeline.revalidate();historyTimeline.repaint();
        SwingUtilities.invokeLater(()->historyScroll.getVerticalScrollBar().setValue(0));
    }
    private static String formatTime(String iso){
        if(iso==null||iso.isBlank())return "";
        try{
            var dt=java.time.LocalDateTime.parse(iso.length()>19?iso.substring(0,19):iso);
            return dt.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"));
        }catch(Exception e){return iso;}
    }
}
