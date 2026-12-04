package vn.quanlythuctap.api;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import vn.quanlythuctap.api.InternshipTypes.*;

/** Pure TCP Socket client for the Swing internship desktop application. */
public final class InternshipSocketClient {
    private final SocketClient client;

    public InternshipSocketClient(String host, int port) {
        this.client = new SocketClient(host, port);
    }

    public InternshipSocketClient(SocketClient client) {
        this.client = client;
    }

    public SocketClient socketClient() { return client; }

    public Session login(String username, char[] password) throws IOException, BusinessException {
        try {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("username", username);
            body.put("password", password == null ? "" : new String(password));
            return decode(invoke("INTERNSHIP.LOGIN", null, Map.of(), body), Session.class);
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    public void logout(String token) throws IOException, BusinessException {
        invoke("INTERNSHIP.LOGOUT", token, Map.of(), null);
    }

    public Round[] rounds(String token) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.ROUNDS", token, Map.of(), null), Round[].class);
    }

    public Organisation[] organisations(String token) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.ORGANISATIONS", token, Map.of(), null), Organisation[].class);
    }

    public Dossier[] dossiers(String token) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.DOSSIERS", token, Map.of(), null), Dossier[].class);
    }

    public void submit(String token, long roundId, long organisationId, String position, String description)
            throws IOException, BusinessException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roundId", roundId);
        body.put("organisationId", organisationId);
        body.put("position", position);
        body.put("description", description);
        invoke("INTERNSHIP.SUBMIT", token, Map.of(), body);
    }

    public void decide(String token, long dossierId, boolean approve, String reason)
            throws IOException, BusinessException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("dossierId", dossierId);
        body.put("approve", approve);
        body.put("reason", reason);
        invoke("INTERNSHIP.DECIDE", token, Map.of(), body);
    }

    public PlanRound[] planRounds(String token) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.PLAN_ROUNDS", token, Map.of(), null), PlanRound[].class);
    }

    public DepartmentSummary[] departments(String token) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.DEPARTMENTS", token, Map.of(), null), DepartmentSummary[].class);
    }

    public StudentSummary[] students(String token, long departmentId) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.STUDENTS", token, Map.of("departmentId", Long.toString(departmentId)), null),
                StudentSummary[].class);
    }

    public EligibilityResult[] eligibility(String token, long roundId) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.ELIGIBILITY", token, Map.of("roundId", Long.toString(roundId)), null),
                EligibilityResult[].class);
    }

    public PlanRound createPlanRound(String token, RoundDraft draft) throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.CREATE_PLAN_ROUND", token, Map.of(), draft), PlanRound.class);
    }

    public PlanRound changePlanRoundStatus(String token, long roundId, String status)
            throws IOException, BusinessException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("roundId", roundId);
        body.put("status", status);
        return decode(invoke("INTERNSHIP.CHANGE_PLAN_ROUND_STATUS", token, Map.of(), body), PlanRound.class);
    }

    public EligibilityResult saveEligibility(String token, long roundId, EligibilityDraft draft)
            throws IOException, BusinessException {
        return decode(invoke("INTERNSHIP.SAVE_ELIGIBILITY", token, Map.of("roundId", Long.toString(roundId)), draft),
                EligibilityResult.class);
    }

    private JsonNode invoke(String action, String token, Map<String, String> params, Object payload)
            throws IOException, BusinessException {
        SocketResponse response = client.call(action, token, params, payload).response();
        if (!response.ok()) {
            throw new BusinessException(response.message());
        }
        return response.data();
    }

    private static <T> T decode(JsonNode data, Class<T> type) throws IOException {
        if (data == null || data.isNull()) return null;
        return SocketProtocol.JSON.treeToValue(data, type);
    }
}
