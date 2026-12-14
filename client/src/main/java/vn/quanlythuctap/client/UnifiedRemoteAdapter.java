package vn.quanlythuctap.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.InternshipRemote;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.api.socket.UnifiedSocketClient;
import vn.quanlythuctap.client.ui.SwingErrorMessages;

import java.io.IOException;
import java.rmi.RemoteException;
import java.util.Arrays;
import java.util.Map;

/**
 * Bridges InternshipRemote operations onto UnifiedSocketClient (TCP/TLS)
 * so the Swing client communicates over the Unified Socket Gateway instead of RMI.
 */
final class UnifiedRemoteAdapter implements InternshipRemote, AutoCloseable {
    record LoginMeta(
            boolean mustChangePassword,
            boolean restrictedSession,
            String lastLoginAt,
            String lastLoginIp,
            int failedSinceLastLogin,
            boolean loginDelayed,
            long loginDelayMs
    ) {
        static LoginMeta empty() {
            return new LoginMeta(false, false, "", "", 0, false, 0L);
        }
    }

    private final UnifiedSocketClient socket;
    private final ObjectMapper json = ProtocolEnvelope.mapper();
    private volatile LoginMeta lastLoginMeta = LoginMeta.empty();

    UnifiedRemoteAdapter(UnifiedSocketClient socket) {
        this.socket = socket;
    }

    LoginMeta lastLoginMeta() {
        return lastLoginMeta;
    }

    @Override
    public Session login(String username, char[] password) throws RemoteException, BusinessException {
        try {
            Response resp = socket.send("LOGIN", "", Map.of(
                    "username", username == null ? "" : username,
                    "password", password == null ? "" : new String(password)
            ));
            var payload = resp.payload();
            lastLoginMeta = new LoginMeta(
                    payload != null && payload.path("mustChangePassword").asBoolean(false),
                    payload != null && payload.path("restrictedSession").asBoolean(false),
                    payload == null ? "" : payload.path("lastLoginAt").asText(""),
                    payload == null ? "" : payload.path("lastLoginIp").asText(""),
                    payload == null ? 0 : payload.path("failedSinceLastLogin").asInt(0),
                    payload != null && payload.path("loginDelayed").asBoolean(false),
                    payload == null ? 0L : payload.path("loginDelayMs").asLong(0L)
            );
            return json.treeToValue(payload, Session.class);
        } catch (BusinessException e) {
            throw new BusinessException(SwingErrorMessages.toFriendlyMessage(e));
        } catch (IOException e) {
            throw new RemoteException(SwingErrorMessages.toFriendlyMessage(e), e);
        } finally {
            if (password != null) Arrays.fill(password, '\0');
        }
    }

    void changePassword(String token, char[] currentPassword, char[] newPassword)
            throws RemoteException, BusinessException {
        try {
            socket.send("AUTH_CHANGE_PASSWORD", token, Map.of(
                    "currentPassword", currentPassword == null ? "" : new String(currentPassword),
                    "newPassword", newPassword == null ? "" : new String(newPassword)
            ));
            var prev = lastLoginMeta;
            lastLoginMeta = new LoginMeta(false, false, prev.lastLoginAt(), prev.lastLoginIp(),
                    prev.failedSinceLastLogin(), prev.loginDelayed(), prev.loginDelayMs());
        } catch (BusinessException e) {
            throw new BusinessException(SwingErrorMessages.toFriendlyMessage(e));
        } catch (IOException e) {
            throw new RemoteException(SwingErrorMessages.toFriendlyMessage(e), e);
        } finally {
            if (currentPassword != null) Arrays.fill(currentPassword, '\0');
            if (newPassword != null) Arrays.fill(newPassword, '\0');
        }
    }

    @Override
    public void logout(String token) throws RemoteException {
        try {
            socket.send("LOGOUT", token, null);
        } catch (IOException | BusinessException ignored) {
        }
    }

    @Override
    public Round[] rounds(String token) throws RemoteException, BusinessException {
        return call("ROUNDS", token, null, Round[].class);
    }

    @Override
    public Organisation[] organisations(String token) throws RemoteException, BusinessException {
        return call("ORGANISATIONS", token, null, Organisation[].class);
    }

    @Override
    public Dossier[] dossiers(String token) throws RemoteException, BusinessException {
        return call("DOSSIERS", token, null, Dossier[].class);
    }

    @Override
    public void submit(String token, long roundId, long organisationId, String position, String description)
            throws RemoteException, BusinessException {
        call("SUBMIT_DOSSIER", token, Map.of(
                "roundId", roundId,
                "organisationId", organisationId,
                "position", position == null ? "" : position,
                "description", description == null ? "" : description
        ), Map.class);
    }

    @Override
    public void decide(String token, long dossierId, boolean approve, String reason)
            throws RemoteException, BusinessException {
        call("DECIDE_DOSSIER", token, Map.of(
                "dossierId", dossierId,
                "approve", approve,
                "reason", reason == null ? "" : reason
        ), Map.class);
    }

    @Override
    public PlanRound[] planRounds(String token) throws RemoteException, BusinessException {
        return call("PLAN_ROUNDS", token, null, PlanRound[].class);
    }

    @Override
    public DepartmentSummary[] departments(String token) throws RemoteException, BusinessException {
        return call("DEPARTMENTS", token, null, DepartmentSummary[].class);
    }

    @Override
    public StudentSummary[] students(String token, long departmentId) throws RemoteException, BusinessException {
        return call("STUDENTS", token, Map.of("departmentId", departmentId), StudentSummary[].class);
    }

    @Override
    public EligibilityResult[] eligibility(String token, long roundId) throws RemoteException, BusinessException {
        return call("ELIGIBILITY", token, Map.of("roundId", roundId), EligibilityResult[].class);
    }

    @Override
    public PlanRound createPlanRound(String token, RoundDraft draft) throws RemoteException, BusinessException {
        return call("CREATE_PLAN_ROUND", token, draft, PlanRound.class);
    }

    @Override
    public PlanRound changePlanRoundStatus(String token, long roundId, String status)
            throws RemoteException, BusinessException {
        return call("CHANGE_PLAN_ROUND_STATUS", token, Map.of(
                "roundId", roundId,
                "status", status == null ? "" : status
        ), PlanRound.class);
    }

    @Override
    public EligibilityResult saveEligibility(String token, long roundId, EligibilityDraft draft)
            throws RemoteException, BusinessException {
        return call("SAVE_ELIGIBILITY", token, Map.of("roundId", roundId, "draft", draft), EligibilityResult.class);
    }

    private <T> T call(String action, String token, Object payload, Class<T> responseType)
            throws RemoteException, BusinessException {
        try {
            Response resp = socket.send(action, token, payload);
            return json.treeToValue(resp.payload(), responseType);
        } catch (BusinessException e) {
            throw new BusinessException(SwingErrorMessages.toFriendlyMessage(e));
        } catch (IOException e) {
            throw new RemoteException(SwingErrorMessages.toFriendlyMessage(e), e);
        }
    }

    @Override
    public void close() {
        socket.close();
    }
}
