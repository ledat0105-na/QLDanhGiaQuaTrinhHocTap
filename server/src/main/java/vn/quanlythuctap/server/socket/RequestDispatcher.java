package vn.quanlythuctap.server.socket;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import vn.quanlythuctap.api.BusinessException;
import vn.quanlythuctap.api.ConflictException;
import vn.quanlythuctap.api.DocumentTypes.Draft;
import vn.quanlythuctap.api.GradeTypes.Component;
import vn.quanlythuctap.api.GradeTypes.DraftRow;
import vn.quanlythuctap.api.InternshipRemote.EligibilityDraft;
import vn.quanlythuctap.api.InternshipRemote.RoundDraft;
import vn.quanlythuctap.api.InternshipRemote.Session;
import vn.quanlythuctap.api.socket.ProtocolEnvelope;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.ErrorCode;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Request;
import vn.quanlythuctap.api.socket.ProtocolEnvelope.Response;
import vn.quanlythuctap.server.controller.InternshipController;
import vn.quanlythuctap.server.model.AcademicCatalogStore;
import vn.quanlythuctap.server.model.ClassRosterStore;
import vn.quanlythuctap.server.model.CourseClassStore;
import vn.quanlythuctap.server.model.DocumentService;
import vn.quanlythuctap.server.model.GradeService;
import vn.quanlythuctap.server.model.OtpPasswordResetService;
import vn.quanlythuctap.server.model.WorkflowEvidence;
import vn.quanlythuctap.server.model.WorkflowExtensions;
import vn.quanlythuctap.server.model.WorkflowProcessService;
import vn.quanlythuctap.server.model.WorkflowStore;
import vn.quanlythuctap.server.monitoring.DbMonitor;
import vn.quanlythuctap.server.theodoi.TrackingStore;

import java.sql.SQLException;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Central request router for the Unified Socket Gateway.
 * Enforces protocol version, authentication, server-side RBAC, idempotency for mutating requests,
 * and emits monitoring events.
 */
public final class RequestDispatcher {
    public static final String SERVER_VERSION = "1.0.0";
    public static final String MIN_SUPPORTED_CLIENT_VERSION = "1.0.0";
    private static final int MAX_IDEMPOTENCY_ENTRIES = 2000;
    private static final long IDEMPOTENCY_TTL_MS = 5 * 60 * 1000L;

    private static final Set<String> RESTRICTED_ALLOWED_ACTIONS = Set.of(
            "AUTH_CHANGE_PASSWORD", "LOGOUT"
    );

    private static final Set<String> MUTATING_ACTIONS = Set.of(
            "SUBMIT_DOSSIER", "DECIDE_DOSSIER", "CREATE_PLAN_ROUND", "CHANGE_PLAN_ROUND_STATUS",
            "SAVE_ELIGIBILITY",
            "DOC_CREATE", "DOC_SUBMIT", "DOC_SIGN", "DOC_CHECK_ADMIN", "DOC_RETURN", "DOC_STAMP", "DOC_ISSUE", "DOC_RECEIVE",
            "GRADE_CONFIGURE", "GRADE_SAVE", "GRADE_SUBMIT",
            "CATALOG_CREATE", "CATALOG_UPDATE", "CATALOG_CHANGE_STATUS",
            "COURSE_CLASS_CREATE", "COURSE_CLASS_UPDATE", "COURSE_CLASS_ASSIGN_TEACHER", "COURSE_CLASS_CHANGE_STATUS",
            "CLASS_ROSTER_ADD", "CLASS_ROSTER_CHANGE_STATUS",
            "WF_PRELIMINARY", "WF_PLAN_STEP", "WF_DOSSIER_PROCESS", "WF_FINAL_REPORT", "WF_FINAL_CHECKLIST",
            "WF_DOSSIER_ADJUST", "WF_DOSSIER_VERIFY", "WF_DOSSIER_FACULTY_REVIEW",
            "WF_DOSSIER_ASSIGN_ADVISOR", "WF_DOSSIER_INTAKE", "WF_DOSSIER_UNIT_DECISION",
            "WF_CREDIT_THRESHOLD_SAVE", "WF_CREDIT_SAVE", "WF_CREDIT_VERIFY", "WF_CREDIT_PROPOSE",
            "NOTIFICATIONS_READ",
            "TRACKING_UNIT_CONFIRM", "TRACKING_FACULTY_REVIEW", "TRACKING_FACULTY_APPROVE", "TRACKING_ACADEMIC_RECORD",
            "TRACKING_CRITERIA_SAVE", "TRACKING_SCHEDULE_CREATE", "TRACKING_SCHEDULE_UPDATE",
            "TRACKING_LOG_CREATE", "TRACKING_LOG_UPDATE", "TRACKING_LOG_CONFIRM",
            "TRACKING_COMMENT_SAVE", "TRACKING_SCORE_SAVE",
            "ACCOUNT_CREATE", "ACCOUNT_UPDATE", "STUDENT_CREATE", "STUDENT_UPDATE",
            "AUTH_UNLOCK_ACCOUNT"
    );

    private record CachedResponse(Response response, long createdAtMs) {}

    private final ObjectMapper json = ProtocolEnvelope.mapper();
    private final InternshipController authAndCore;
    private final DocumentService documentService;
    private final GradeService gradeService;
    private final ClientSessionManager sessionManager;
    private final SocketEventListener events;
    private final LoginRateLimiter rateLimiter;
    private volatile DistributedUsernameGuard distributedUsernameGuard = DistributedUsernameGuard.disabled();
    private volatile Set<String> customTrustedProxies;
    private volatile java.util.concurrent.Semaphore loginConcurrencyGuard =
            new java.util.concurrent.Semaphore(
                    parseIntEnv("LOGIN_MAX_CONCURRENT", Math.max(8, Runtime.getRuntime().availableProcessors() * 2), 1),
                    true);
    private volatile long loginQueueTimeoutMs = parseLongEnv("LOGIN_QUEUE_TIMEOUT_MS", 5_000L, 50L);
    private final java.util.concurrent.ConcurrentHashMap<String, java.util.Deque<Long>> handshakeHits =
            new java.util.concurrent.ConcurrentHashMap<>();
    private volatile int maxHandshakePerMinute = parseIntEnv("HANDSHAKE_MAX_PER_MINUTE", 300, 1);
    private volatile AcademicSocketHandlers academicHandlers;
    private volatile WorkflowSocketHandlers workflowHandlers;
    private volatile OtpPasswordResetService otpResetService;
    private volatile vn.quanlythuctap.server.report.ReportExportService reportExportService;
    private volatile vn.quanlythuctap.server.report.ExecutiveDashboardService dashboardService;
    private volatile vn.quanlythuctap.server.report.BulkExcelImportService bulkImportService;
    private volatile vn.quanlythuctap.server.monitoring.AuditLogService auditLogService;
    private volatile vn.quanlythuctap.server.model.SessionStore sessionStore;
    private volatile vn.quanlythuctap.server.notification.AsyncEmailNotificationService emailNotificationService;
    private volatile WorkflowStore workflowStore;
    private volatile vn.quanlythuctap.server.model.AuthHardeningService authHardeningService;
    private volatile boolean customAuthHardening;
    private volatile LoginRateLimiter changePasswordLimiter = new LoginRateLimiter(
            vn.quanlythuctap.server.model.AuthHardeningConfig.DEFAULT_CHANGE_PASSWORD_MAX_ATTEMPTS,
            vn.quanlythuctap.server.model.AuthHardeningConfig.DEFAULT_CHANGE_PASSWORD_WINDOW_SECONDS * 1000L,
            vn.quanlythuctap.server.model.AuthHardeningConfig.DEFAULT_CHANGE_PASSWORD_LOCKOUT_SECONDS * 1000L
    );
    private final Set<String> restrictedTokenHashes = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.ConcurrentHashMap<String, vn.quanlythuctap.server.model.AuthHardeningStore.LoginInfoSnapshot> loginInfoByTokenHash =
            new java.util.concurrent.ConcurrentHashMap<>();

    private final Map<String, CachedResponse> idempotencyCache = Collections.synchronizedMap(
            new LinkedHashMap<>(256, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, CachedResponse> eldest) {
                    return size() > MAX_IDEMPOTENCY_ENTRIES;
                }
            }
    );

    public RequestDispatcher(
            InternshipController authAndCore,
            DocumentService documentService,
            GradeService gradeService,
            ClientSessionManager sessionManager,
            SocketEventListener events
    ) {
        this(authAndCore, documentService, gradeService, sessionManager, events, new LoginRateLimiter());
    }

    public RequestDispatcher(
            InternshipController authAndCore,
            DocumentService documentService,
            GradeService gradeService,
            ClientSessionManager sessionManager,
            SocketEventListener events,
            LoginRateLimiter rateLimiter
    ) {
        this.authAndCore = authAndCore;
        this.documentService = documentService;
        this.gradeService = gradeService;
        this.sessionManager = sessionManager;
        this.events = events == null ? SocketEventListener.NOOP : events;
        this.rateLimiter = rateLimiter == null ? new LoginRateLimiter() : rateLimiter;
    }

    public RequestDispatcher withAcademicStores(
            AcademicCatalogStore catalogStore,
            CourseClassStore courseClassStore,
            ClassRosterStore classRosterStore
    ) {
        this.academicHandlers = new AcademicSocketHandlers(json, catalogStore, courseClassStore, classRosterStore);
        return this;
    }

    public RequestDispatcher withWorkflowServices(
            WorkflowStore store,
            WorkflowProcessService process,
            WorkflowExtensions extensions,
            WorkflowEvidence evidence,
            TrackingStore tracking
    ) {
        this.workflowStore = store;
        this.workflowHandlers = new WorkflowSocketHandlers(json, store, process, extensions, evidence, tracking);
        if (store != null) {
            try {
                this.reportExportService = new vn.quanlythuctap.server.report.ReportExportService(store, gradeService);
            } catch (LinkageError ignored) {
                // Optional PDF/Excel runtime dependencies not present (e.g. lightweight client UI smoke).
            }
            this.dashboardService = new vn.quanlythuctap.server.report.ExecutiveDashboardService(store);
            try {
                this.bulkImportService = new vn.quanlythuctap.server.report.BulkExcelImportService(store, gradeService);
            } catch (LinkageError ignored) {
                // Optional Excel runtime dependencies not present.
            }
        }
        if (store != null && this.otpResetService == null) {
            this.otpResetService = new OtpPasswordResetService(store);
        }
        syncAuthHardeningWiring();
        return this;
    }

    public RequestDispatcher withEmailNotificationService(vn.quanlythuctap.server.notification.AsyncEmailNotificationService svc) {
        if (svc != null) this.emailNotificationService = svc;
        return this;
    }

    public RequestDispatcher withAuditLogService(vn.quanlythuctap.server.monitoring.AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
        return this;
    }

    public RequestDispatcher withSessionStore(vn.quanlythuctap.server.model.SessionStore sessionStore) {
        this.sessionStore = sessionStore;
        syncAuthHardeningWiring();
        return this;
    }

    public RequestDispatcher withAuthHardening(vn.quanlythuctap.server.model.AuthHardeningService service) {
        this.authHardeningService = service;
        this.customAuthHardening = (service != null);
        if (service != null) {
            var cfg = service.config();
            this.changePasswordLimiter = new LoginRateLimiter(
                    cfg.changePasswordMaxAttempts(),
                    cfg.changePasswordWindowSeconds() * 1000L,
                    cfg.changePasswordLockoutSeconds() * 1000L
            );
        }
        syncAuthHardeningWiring();
        return this;
    }

    public RequestDispatcher withDistributedUsernameGuard(DistributedUsernameGuard guard) {
        this.distributedUsernameGuard = guard == null ? DistributedUsernameGuard.disabled() : guard;
        return this;
    }

    public RequestDispatcher withTrustedProxies(Set<String> proxies) {
        this.customTrustedProxies = proxies == null ? null : Set.copyOf(proxies);
        return this;
    }

    private void syncAuthHardeningWiring() {
        if (!customAuthHardening && workflowStore != null) {
            var existingStore = authHardeningService != null
                    ? authHardeningService.store()
                    : new vn.quanlythuctap.server.model.DemoAuthHardeningStore();
            this.authHardeningService = new vn.quanlythuctap.server.model.AuthHardeningService(
                    workflowStore, existingStore, sessionStore,
                    vn.quanlythuctap.server.model.AuthHardeningConfig.demoDefaults()
            );
        }
        if (workflowHandlers != null && authHardeningService != null) {
            workflowHandlers.setAuthHardeningService(authHardeningService);
        }
        if (otpResetService != null && authHardeningService != null) {
            otpResetService.withAuthHardening(
                    authHardeningService.config(),
                    authHardeningService.store(),
                    sessionStore
            );
        }
    }

    public RequestDispatcher withLoginConcurrencyLimit(int maxConcurrentLogins, long queueTimeoutMs) {
        this.loginConcurrencyGuard = new java.util.concurrent.Semaphore(Math.max(1, maxConcurrentLogins), true);
        this.loginQueueTimeoutMs = Math.max(50L, queueTimeoutMs);
        return this;
    }

    public RequestDispatcher withHandshakeRateLimit(int maxPerMinute) {
        this.maxHandshakePerMinute = Math.max(1, maxPerMinute);
        return this;
    }

    public RequestDispatcher withOtpResetService(OtpPasswordResetService otpResetService) {
        this.otpResetService = otpResetService;
        syncAuthHardeningWiring();
        return this;
    }

    public Response dispatch(String clientId, String remoteIp, Request request) {
        long startNs = System.nanoTime();
        String reqId = (request != null && request.requestId() != null && !request.requestId().isBlank())
                ? request.requestId().trim()
                : "req-" + java.util.UUID.randomUUID().toString().substring(0, 8);
        String action = (request != null && request.action() != null) ? request.action().trim() : "";

        vn.quanlythuctap.server.monitoring.DbMonitor.setRequestId(reqId);
        bindMdcRequestId(reqId);
        try {
            return dispatchWithRequestId(clientId, remoteIp, request, reqId, action, startNs);
        } finally {
            vn.quanlythuctap.server.monitoring.DbMonitor.clearRequestId();
            clearMdcRequestId();
        }
    }

    private static void bindMdcRequestId(String reqId) {
        try {
            org.slf4j.MDC.put("requestId", reqId);
        } catch (NoClassDefFoundError ignored) {
            // Optional when RequestDispatcher is embedded on minimal test classpaths without slf4j-api
        }
    }

    private static void clearMdcRequestId() {
        try {
            org.slf4j.MDC.remove("requestId");
        } catch (NoClassDefFoundError ignored) {
            // Optional when RequestDispatcher is embedded on minimal test classpaths without slf4j-api
        }
    }

    private Response dispatchWithRequestId(String clientId, String remoteIp, Request request,
                                           String reqId, String action, long startNs) {
        if (request == null || action.isEmpty()) {
            return finish(clientId, reqId, "INVALID", 0, null, startNs,
                    Response.error(reqId, ErrorCode.INVALID_REQUEST, "Yêu cầu không hợp lệ hoặc thiếu action."));
        }
        events.onRequestReceived(clientId, reqId, action, remoteIp);
        if (!ProtocolEnvelope.PROTOCOL_VERSION.equals(request.protocolVersion())) {
            events.onSecurityEvent(clientId, remoteIp, null,
                    "Sai phiên bản giao thức: " + request.protocolVersion(), ErrorCode.UNSUPPORTED_VERSION.name());
            return finish(clientId, reqId, action, 0, null, startNs,
                    Response.error(reqId, ErrorCode.UNSUPPORTED_VERSION,
                            "Phiên bản giao thức không được hỗ trợ: " + request.protocolVersion()));
        }

        JsonNode payload = request.payload() == null ? json.createObjectNode() : request.payload();

        if ("PING".equals(action) || "HANDSHAKE".equals(action)) {
            String effectiveIp = LoginRateLimiter.resolveClientIp(remoteIp, text(payload, "xForwardedFor"), trustedProxies());
            if (!allowHandshake(effectiveIp)) {
                events.onSecurityEvent(clientId, effectiveIp, null,
                        "Vượt giới hạn tần suất " + action + " chưa xác thực.", ErrorCode.RATE_LIMITED.name());
                return finish(clientId, reqId, action, 0, null, startNs,
                        Response.error(reqId, ErrorCode.RATE_LIMITED,
                                "Quá nhiều yêu cầu kiểm tra kết nối. Vui lòng thử lại sau ít phút."));
            }
            String clientVersion = text(payload, "clientVersion");
            boolean compatible = clientVersion.isBlank() || isVersionAtLeast(clientVersion, MIN_SUPPORTED_CLIENT_VERSION);
            Map<String, Object> info = new LinkedHashMap<>();
            info.put("pong", true);
            info.put("serverTime", Instant.now().toString());
            info.put("serverVersion", SERVER_VERSION);
            info.put("protocolVersion", ProtocolEnvelope.PROTOCOL_VERSION);
            info.put("minClientVersion", MIN_SUPPORTED_CLIENT_VERSION);
            info.put("compatible", compatible);
            if (!compatible) {
                info.put("message", "Phiên bản client (" + clientVersion + ") quá cũ. Yêu cầu tối thiểu " + MIN_SUPPORTED_CLIENT_VERSION + ".");
            }
            if ("HANDSHAKE".equals(action) && !compatible && payload.path("strict").asBoolean(false)) {
                return finish(clientId, reqId, action, 0, null, startNs,
                        Response.error(reqId, ErrorCode.UNSUPPORTED_VERSION,
                                "Phiên bản client (" + clientVersion + ") quá cũ. Yêu cầu tối thiểu " + MIN_SUPPORTED_CLIENT_VERSION + "."));
            }
            return finish(clientId, reqId, action, 0, null, startNs, Response.ok(reqId, info));
        }

        String token = request.sessionToken() == null ? "" : request.sessionToken().trim();

        if ("LOGIN".equals(action)) {
            return handleLogin(clientId, remoteIp, reqId, payload, startNs);
        }
        if ("FORGOT_PASSWORD_REQUEST".equals(action)
                || "FORGOT_PASSWORD_VERIFY".equals(action)
                || "FORGOT_PASSWORD_RESET".equals(action)) {
            return handleForgotPassword(clientId, remoteIp, reqId, action, payload, startNs);
        }

        // Idempotency check for mutating actions
        String idemKey = token + "|" + action + "|" + reqId;
        if (MUTATING_ACTIONS.contains(action)) {
            CachedResponse cached = idempotencyCache.get(idemKey);
            if (cached != null && (System.currentTimeMillis() - cached.createdAtMs()) < IDEMPOTENCY_TTL_MS) {
                return finish(clientId, reqId, action, 0, null, startNs, cached.response());
            }
        }

        Session actor = null;
        DbMonitor.setRequestId(reqId);
        try {
            actor = authAndCore.currentSession(token);
            Object result = routeAuthenticated(clientId, remoteIp, actor, token, action, payload);
            Response resp = Response.ok(reqId, result);
            if (MUTATING_ACTIONS.contains(action)) {
                idempotencyCache.put(idemKey, new CachedResponse(resp, System.currentTimeMillis()));
            }
            return finish(clientId, reqId, action, actor.accountId(), actor.name(), startNs, resp);
        } catch (ConflictException e) {
            return finish(clientId, reqId, action, actorId(actor), actorName(actor), startNs,
                    Response.error(reqId, ErrorCode.CONFLICT, e.getMessage()));
        } catch (BusinessException e) {
            ErrorCode code = classifyBusinessError(e.getMessage());
            if (code == ErrorCode.UNAUTHORIZED || code == ErrorCode.FORBIDDEN) {
                events.onSecurityEvent(clientId, remoteIp, actorName(actor), e.getMessage(), code.name());
            }
            return finish(clientId, reqId, action, actorId(actor), actorName(actor), startNs,
                    Response.error(reqId, code, e.getMessage()));
        } catch (IllegalArgumentException e) {
            return finish(clientId, reqId, action, actorId(actor), actorName(actor), startNs,
                    Response.error(reqId, ErrorCode.VALIDATION_ERROR,
                            e.getMessage() == null ? "Dữ liệu đầu vào không hợp lệ." : e.getMessage()));
        } catch (SQLException e) {
            events.onServerError(clientId, reqId, actorName(actor), "Database", ErrorCode.DATABASE_ERROR.name(),
                    "Lỗi truy vấn cơ sở dữ liệu.", e);
            return finish(clientId, reqId, action, actorId(actor), actorName(actor), startNs,
                    Response.error(reqId, ErrorCode.DATABASE_ERROR, "Lỗi xử lý dữ liệu trên server."));
        } catch (Exception e) {
            events.onServerError(clientId, reqId, actorName(actor), "Dispatcher", ErrorCode.INTERNAL_ERROR.name(),
                    "Lỗi hệ thống nội bộ.", e);
            return finish(clientId, reqId, action, actorId(actor), actorName(actor), startNs,
                    Response.error(reqId, ErrorCode.INTERNAL_ERROR, "Không xử lý được yêu cầu trên server."));
        } finally {
            DbMonitor.clearRequestId();
        }
    }

    private Response handleLogin(String clientId, String remoteIp, String reqId, JsonNode payload, long startNs) {
        String username = text(payload, "username");
        String effectiveIp = LoginRateLimiter.resolveClientIp(remoteIp, text(payload, "xForwardedFor"), trustedProxies());
        if (rateLimiter.isBlocked(effectiveIp, username)) {
            events.onSecurityEvent(clientId, effectiveIp, username,
                    "Tạm khóa đăng nhập do thử sai nhiều lần.", ErrorCode.RATE_LIMITED.name());
            return finish(clientId, reqId, "LOGIN", 0, username, startNs,
                    Response.error(reqId, ErrorCode.RATE_LIMITED,
                            "Bạn đã đăng nhập sai quá số lần quy định. Vui lòng thử lại sau ít phút."));
        }
        var distributedEval = distributedUsernameGuard.evaluateBeforeLogin(username);
        long appliedDelayMs = 0L;
        if (distributedEval.active() && distributedEval.delayMs() > 0L) {
            try (var delayLease = distributedUsernameGuard.tryAcquireDelaySlot(username)) {
                if (delayLease == null) {
                    events.onSecurityEvent(clientId, effectiveIp, username,
                            "DISTRIBUTED_DELAY_OVERLOAD username=" + username
                                    + " distinctIps=" + distributedEval.distinctIps()
                                    + " activeDelays=" + distributedUsernameGuard.activeDelayCount(),
                            ErrorCode.RATE_LIMITED.name());
                    return finish(clientId, reqId, "LOGIN", 0, username, startNs,
                            Response.error(reqId, ErrorCode.RATE_LIMITED,
                                    "Hệ thống đang bận xử lý nhiều yêu cầu đăng nhập cùng lúc. Vui lòng thử lại sau giây lát."));
                }
                appliedDelayMs = distributedEval.delayMs();
                try {
                    Thread.sleep(appliedDelayMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        String passwordStr = text(payload, "password");
        char[] password = passwordStr == null ? new char[0] : passwordStr.toCharArray();
        java.util.concurrent.Semaphore guard = loginConcurrencyGuard;
        boolean acquired = false;
        try {
            acquired = guard.tryAcquire(loginQueueTimeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
        }
        if (!acquired) {
            events.onSecurityEvent(clientId, effectiveIp, username,
                    "Hàng đợi đăng nhập đầy (bảo vệ CPU BCrypt).", ErrorCode.RATE_LIMITED.name());
            java.util.Arrays.fill(password, '\0');
            return finish(clientId, reqId, "LOGIN", 0, username, startNs,
                    Response.error(reqId, ErrorCode.RATE_LIMITED,
                            "Hệ thống đang bận xử lý nhiều yêu cầu đăng nhập, vui lòng thử lại sau giây lát."));
        }
        try {
            Session session = authAndCore.login(username, password, effectiveIp, false);
            rateLimiter.recordSuccess(effectiveIp, username);
            sessionManager.bindAuthenticatedUser(clientId, username, session);
            boolean mustChange = authHardeningService != null
                    && authHardeningService.requiresPasswordChange(session.accountId());
            var loginInfo = authHardeningService == null
                    ? vn.quanlythuctap.server.model.AuthHardeningStore.LoginInfoSnapshot.empty()
                    : authHardeningService.onLoginSuccess(session.accountId(), effectiveIp);
            String tokenHash = vn.quanlythuctap.server.model.SessionStore.hashToken(session.token());
            if (mustChange) {
                restrictedTokenHashes.add(tokenHash);
            } else {
                restrictedTokenHashes.remove(tokenHash);
            }
            if (loginInfoByTokenHash.size() > 5000) {
                loginInfoByTokenHash.clear();
            }
            loginInfoByTokenHash.put(tokenHash, loginInfo);
            events.onUserAuthenticated(clientId, effectiveIp, session.accountId(), username, session.role());
            Map<String, Object> loginPayload = new LinkedHashMap<>();
            loginPayload.put("token", session.token());
            loginPayload.put("accountId", session.accountId());
            loginPayload.put("name", session.name());
            loginPayload.put("role", session.role());
            loginPayload.put("student", session.student());
            loginPayload.put("facultyHead", session.facultyHead());
            loginPayload.put("mustChangePassword", mustChange);
            loginPayload.put("restrictedSession", mustChange);
            loginPayload.put("lastLoginAt", loginInfo.lastLoginAt());
            loginPayload.put("lastLoginIp", loginInfo.lastLoginIp());
            loginPayload.put("failedSinceLastLogin", loginInfo.failedSinceLastLogin());
            loginPayload.put("loginDelayed", appliedDelayMs > 0L);
            loginPayload.put("loginDelayMs", appliedDelayMs);
            return finish(clientId, reqId, "LOGIN", session.accountId(), username, startNs,
                    Response.ok(reqId, loginPayload));
        } catch (BusinessException e) {
            rateLimiter.recordFailure(effectiveIp, username);
            var distFailure = distributedUsernameGuard.recordFailure(effectiveIp, username);
            if (distFailure.shouldAlert()) {
                events.onSecurityEvent(clientId, effectiveIp, username,
                        "DISTRIBUTED_LOGIN_ATTACK_WARN username=" + username
                                + " distinctIps=" + distFailure.distinctIps()
                                + " failures=" + distFailure.totalFailures()
                                + " delayMs=" + distFailure.delayMs(),
                        "AUDIT");
            }
            if (authHardeningService != null) {
                authHardeningService.onLoginFailure(username);
            }
            events.onSecurityEvent(clientId, effectiveIp, username, "Đăng nhập thất bại: " + e.getMessage(),
                    ErrorCode.UNAUTHORIZED.name());
            return finish(clientId, reqId, "LOGIN", 0, username, startNs,
                    Response.error(reqId, ErrorCode.UNAUTHORIZED, e.getMessage()));
        } catch (Exception e) {
            events.onServerError(clientId, reqId, username, "Auth", ErrorCode.INTERNAL_ERROR.name(),
                    "Lỗi xác thực tài khoản.", e);
            return finish(clientId, reqId, "LOGIN", 0, username, startNs,
                    Response.error(reqId, ErrorCode.INTERNAL_ERROR, "Không thể xác thực tài khoản lúc này."));
        } finally {
            guard.release();
            java.util.Arrays.fill(password, '\0');
        }
    }

    private Set<String> trustedProxies() {
        if (customTrustedProxies != null) return customTrustedProxies;
        String raw = System.getProperty("trusted.proxies", System.getenv("TRUSTED_PROXIES"));
        if (raw == null || raw.isBlank()) return Set.of();
        return java.util.Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(java.util.stream.Collectors.toSet());
    }

    private Response handleForgotPassword(
            String clientId, String remoteIp, String reqId, String action, JsonNode payload, long startNs
    ) {
        String username = text(payload, "username");
        try {
            if (otpResetService == null) {
                throw new BusinessException("Dịch vụ đặt lại mật khẩu chưa được kích hoạt.");
            }
            Object result = switch (action) {
                case "FORGOT_PASSWORD_REQUEST" ->
                        otpResetService.requestOtp(username, text(payload, "email"));
                case "FORGOT_PASSWORD_VERIFY" ->
                        otpResetService.verifyOtp(username, text(payload, "otp"));
                case "FORGOT_PASSWORD_RESET" -> {
                    String newPass = text(payload, "newPassword");
                    char[] chars = newPass == null ? new char[0] : newPass.toCharArray();
                    Object res = otpResetService.resetPassword(username, text(payload, "resetToken"), chars);
                    events.onSecurityEvent(clientId, remoteIp, username,
                            "FORGOT_PASSWORD_RESET username=" + username + " ip=" + remoteIp,
                            "AUDIT");
                    yield res;
                }
                default -> throw new BusinessException("UNSUPPORTED_ACTION:" + action);
            };
            return finish(clientId, reqId, action, 0, username, startNs, Response.ok(reqId, result));
        } catch (BusinessException e) {
            events.onSecurityEvent(clientId, remoteIp, username, "Quên mật khẩu (" + action + "): " + e.getMessage(),
                    ErrorCode.VALIDATION_ERROR.name());
            return finish(clientId, reqId, action, 0, username, startNs,
                    Response.error(reqId, ErrorCode.VALIDATION_ERROR, e.getMessage()));
        } catch (IllegalArgumentException e) {
            return finish(clientId, reqId, action, 0, username, startNs,
                    Response.error(reqId, ErrorCode.VALIDATION_ERROR, e.getMessage()));
        } catch (Exception e) {
            events.onServerError(clientId, reqId, username, "ForgotPassword", ErrorCode.INTERNAL_ERROR.name(),
                    "Lỗi xử lý quên mật khẩu.", e);
            return finish(clientId, reqId, action, 0, username, startNs,
                    Response.error(reqId, ErrorCode.INTERNAL_ERROR, "Không thể xử lý yêu cầu đặt lại mật khẩu."));
        }
    }

    private Object routeAuthenticated(
            String clientId,
            String remoteIp,
            Session actor,
            String token,
            String action,
            JsonNode payload
    ) throws Exception {
        String tokenHash = vn.quanlythuctap.server.model.SessionStore.hashToken(token);
        if (restrictedTokenHashes.contains(tokenHash) && !RESTRICTED_ALLOWED_ACTIONS.contains(action)) {
            throw new BusinessException(
                    "Phiên đăng nhập đang ở chế độ hạn chế: bạn bắt buộc phải đổi mật khẩu trước khi thực hiện thao tác khác.");
        }
        return switch (action) {
            case "ME" -> actor;
            case "LOGOUT" -> {
                authAndCore.logout(token);
                restrictedTokenHashes.remove(tokenHash);
                loginInfoByTokenHash.remove(tokenHash);
                sessionManager.clearAuthentication(clientId);
                events.onUserLogout(clientId, remoteIp, actor.accountId(), actor.name());
                yield Map.of("loggedOut", true);
            }
            case "AUTH_CHANGE_PASSWORD" -> {
                if (authHardeningService == null) {
                    throw new BusinessException("Dịch vụ đổi mật khẩu chưa được kích hoạt.");
                }
                String effectiveIp = LoginRateLimiter.resolveClientIp(remoteIp, text(payload, "xForwardedFor"), trustedProxies());
                String rateKey = "acct:" + actor.accountId();
                if (changePasswordLimiter.isBlocked(effectiveIp, rateKey)) {
                    events.onSecurityEvent(clientId, effectiveIp, actor.name(),
                            "Tạm khóa đổi mật khẩu do nhập sai nhiều lần.", ErrorCode.RATE_LIMITED.name());
                    throw new BusinessException("Bạn đã thử đổi mật khẩu sai quá số lần quy định. Vui lòng thử lại sau ít phút.");
                }
                String curStr = text(payload, "currentPassword");
                String newStr = text(payload, "newPassword");
                char[] curChars = curStr == null ? new char[0] : curStr.toCharArray();
                char[] newChars = newStr == null ? new char[0] : newStr.toCharArray();
                try {
                    authHardeningService.changeOwnPassword(actor, curChars, newChars, token);
                } catch (BusinessException be) {
                    if (be.getMessage() != null && be.getMessage().contains("Mật khẩu hiện tại không chính xác")) {
                        changePasswordLimiter.recordFailure(effectiveIp, rateKey);
                    }
                    throw be;
                }
                changePasswordLimiter.recordSuccess(effectiveIp, rateKey);
                restrictedTokenHashes.remove(tokenHash);
                events.onSecurityEvent(clientId, effectiveIp, actor.name(),
                        "AUTH_CHANGE_PASSWORD accountId=" + actor.accountId() + " ip=" + effectiveIp,
                        "AUDIT");
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("changed", true);
                out.put("mustChangePassword", false);
                out.put("restrictedSession", false);
                yield out;
            }
            case "AUTH_ADMIN_RESET_PASSWORD" -> {
                if (authHardeningService == null) {
                    throw new BusinessException("Dịch vụ đặt lại mật khẩu quản trị chưa được kích hoạt.");
                }
                long targetAccountId = reqLong(payload, "accountId");
                String effectiveIp = LoginRateLimiter.resolveClientIp(remoteIp, text(payload, "xForwardedFor"), trustedProxies());
                var res = authHardeningService.adminResetPassword(actor, targetAccountId);
                events.onSecurityEvent(clientId, effectiveIp, actor.name(),
                        "AUTH_ADMIN_RESET_PASSWORD targetAccountId=" + res.accountId()
                                + " targetUsername=" + res.username() + " ip=" + effectiveIp,
                        "AUDIT");
                Map<String, Object> out = new LinkedHashMap<>();
                out.put("accountId", res.accountId());
                out.put("username", res.username());
                out.put("temporaryPassword", res.temporaryPassword());
                out.put("mustChangePassword", res.mustChangePassword());
                out.put("shownOnce", true);
                yield out;
            }
            case "AUTH_LOGIN_INFO" -> {
                var snap = loginInfoByTokenHash.get(tokenHash);
                if (snap == null && authHardeningService != null) {
                    var state = authHardeningService.store().getState(actor.accountId());
                    snap = new vn.quanlythuctap.server.model.AuthHardeningStore.LoginInfoSnapshot(
                            state.lastLoginAt() == null ? "" : state.lastLoginAt().toString(),
                            state.lastLoginIp() == null ? "" : state.lastLoginIp(),
                            state.failedSinceLastLogin()
                    );
                }
                if (snap == null) {
                    snap = vn.quanlythuctap.server.model.AuthHardeningStore.LoginInfoSnapshot.empty();
                }
                Map<String, Object> info = new LinkedHashMap<>();
                info.put("accountId", actor.accountId());
                info.put("lastLoginAt", snap.lastLoginAt());
                info.put("lastLoginIp", snap.lastLoginIp());
                info.put("failedSinceLastLogin", snap.failedSinceLastLogin());
                yield info;
            }
            case "AUTH_LOCKED_LIST" -> {
                if (!"QUAN_TRI".equals(actor.role())) {
                    throw new BusinessException("Chỉ Quản trị viên mới có quyền xem danh sách tài khoản đang bị khóa.");
                }
                var locked = rateLimiter.listLocked();
                yield Map.of("count", locked.size(), "items", locked);
            }
            case "AUTH_UNLOCK_ACCOUNT" -> {
                if (!"QUAN_TRI".equals(actor.role())) {
                    throw new BusinessException("Chỉ Quản trị viên mới có quyền mở khóa đăng nhập tài khoản.");
                }
                String targetUser = text(payload, "username").trim();
                if (targetUser.isEmpty()) {
                    throw new IllegalArgumentException("Thiếu tên đăng nhập cần mở khóa.");
                }
                String targetIp = text(payload, "remoteIp").trim();
                boolean unlocked = rateLimiter.unlock(targetUser, targetIp);
                String effectiveIp = LoginRateLimiter.resolveClientIp(remoteIp, text(payload, "xForwardedFor"), trustedProxies());
                events.onSecurityEvent(clientId, effectiveIp, actor.name(),
                        "AUTH_UNLOCK_ACCOUNT targetUsername=" + targetUser
                                + (targetIp.isEmpty() ? " scope=ALL_IPS" : " targetIp=" + targetIp)
                                + " unlocked=" + unlocked + " ip=" + effectiveIp,
                        "AUDIT");
                yield Map.of("username", targetUser, "remoteIp", targetIp, "unlocked", unlocked);
            }
            // Core Internship / RMI-equivalent actions
            case "ROUNDS" -> authAndCore.rounds(token);
            case "ORGANISATIONS" -> authAndCore.organisations(token);
            case "DOSSIERS" -> authAndCore.dossiers(token);
            case "SUBMIT_DOSSIER" -> {
                authAndCore.submit(
                        token,
                        reqLong(payload, "roundId"),
                        optLong(payload, "organisationId", 0L),
                        text(payload, "position"),
                        text(payload, "description")
                );
                yield Map.of("submitted", true);
            }
            case "DECIDE_DOSSIER" -> {
                authAndCore.decide(
                        token,
                        reqLong(payload, "dossierId"),
                        reqBool(payload, "approve"),
                        text(payload, "reason")
                );
                yield Map.of("decided", true);
            }
            case "PLAN_ROUNDS" -> authAndCore.planRounds(token);
            case "DEPARTMENTS" -> authAndCore.departments(token);
            case "STUDENTS" -> authAndCore.students(token, reqLong(payload, "departmentId"));
            case "ELIGIBILITY" -> authAndCore.eligibility(token, reqLong(payload, "roundId"));
            case "CREATE_PLAN_ROUND" -> authAndCore.createPlanRound(
                    token,
                    json.treeToValue(payload, RoundDraft.class)
            );
            case "CHANGE_PLAN_ROUND_STATUS" -> authAndCore.changePlanRoundStatus(
                    token,
                    reqLong(payload, "roundId"),
                    text(payload, "status")
            );
            case "SAVE_ELIGIBILITY" -> authAndCore.saveEligibility(
                    token,
                    reqLong(payload, "roundId"),
                    json.treeToValue(payload.get("draft") != null ? payload.get("draft") : payload, EligibilityDraft.class)
            );

            // Document (VB-01..03) actions
            case "DOC_DOSSIERS" -> requireDocs().dossiers(actor);
            case "DOC_TEMPLATES" -> requireDocs().templates();
            case "DOC_VERSIONS" -> requireDocs().versions(actor, reqLong(payload, "dossierId"));
            case "DOC_CREATE" -> requireDocs().create(
                    actor,
                    reqLong(payload, "dossierId"),
                    json.treeToValue(payload.get("draft") != null ? payload.get("draft") : payload, Draft.class)
            );
            case "DOC_SUBMIT", "DOC_SIGN", "DOC_CHECK_ADMIN", "DOC_RETURN", "DOC_STAMP", "DOC_ISSUE", "DOC_RECEIVE" -> {
                String docAction = action.substring("DOC_".length());
                yield requireDocs().act(
                        actor,
                        reqLong(payload, "dossierId"),
                        text(payload, "type"),
                        reqInt(payload, "revision"),
                        docAction,
                        text(payload, "detail")
                );
            }

            // Grade (HAI-01..03) actions
            case "GRADE_GROUPS" -> requireGrades().groups(actor);
            case "GRADE_VIEW" -> requireGrades().view(actor, reqLong(payload, "roundId"));
            case "GRADE_PREVIEW" -> requireGrades().preview(actor, reqLong(payload, "roundId"));
            case "GRADE_SUBMIT" -> requireGrades().submit(actor, reqLong(payload, "roundId"), reqLong(payload, "revision"));
            case "GRADE_CONFIGURE" -> {
                List<Component> components = json.convertValue(
                        payload.get("components"),
                        new TypeReference<List<Component>>() {}
                );
                yield requireGrades().configure(actor, reqLong(payload, "roundId"), reqLong(payload, "revision"), components);
            }
            case "GRADE_SAVE" -> {
                List<DraftRow> rows = json.convertValue(
                        payload.get("rows"),
                        new TypeReference<List<DraftRow>>() {}
                );
                yield requireGrades().save(actor, reqLong(payload, "roundId"), reqLong(payload, "revision"), rows);
            }

            // Academic Catalog, Course Class & Class Roster actions
            case "CATALOG_LIST", "CATALOG_CREATE", "CATALOG_UPDATE", "CATALOG_CHANGE_STATUS",
                 "COURSE_CLASS_LIST", "TEACHER_LIST", "COURSE_CLASS_CREATE", "COURSE_CLASS_UPDATE",
                 "COURSE_CLASS_ASSIGN_TEACHER", "COURSE_CLASS_CHANGE_STATUS",
                 "CLASS_ROSTER_LIST", "CLASS_ROSTER_ADD", "CLASS_ROSTER_CHANGE_STATUS" -> {
                if (academicHandlers == null) {
                    throw new BusinessException("Dịch vụ Học vụ chưa được kích hoạt.");
                }
                yield academicHandlers.handle(actor, action, payload);
            }

            // WorkflowWindow JSON actions (Phase 10.3A)
            case "WF_CASES", "WF_CANDIDATES", "WF_ROUNDS", "EVIDENCE_LIST",
                 "EVIDENCE_UPLOAD_INIT", "EVIDENCE_UPLOAD_CHUNK", "EVIDENCE_UPLOAD_COMPLETE", "EVIDENCE_UPLOAD_ABORT",
                 "EVIDENCE_DOWNLOAD_INIT", "EVIDENCE_DOWNLOAD_CHUNK",
                 "WF_PRELIMINARY", "WF_PLAN_STEP", "WF_DOSSIER_PROCESS",
                 "WF_FINAL_REPORT", "WF_FINAL_CHECKLIST", "WF_DOSSIER_ADJUST",
                 "WF_DOSSIER_VERIFY", "WF_DOSSIER_FACULTY_REVIEW",
                 "WF_ADVISORS", "WF_DOSSIER_ASSIGN_ADVISOR", "WF_DOSSIER_INTAKE",
                 "WF_UNIT_CONTACTS", "WF_DOSSIER_UNIT_DECISION",
                 "WF_CREDIT_CLASS_VIEW", "WF_CREDIT_THRESHOLD_SAVE", "WF_CREDIT_SAVE",
                 "WF_CREDIT_VERIFY", "WF_CREDIT_HISTORY", "WF_CREDIT_PROPOSE",
                 "WF_STUDENT_SUBMISSION_CHECK",
                 "NOTIFICATIONS_LIST", "NOTIFICATIONS_READ",
                 "TRACKING_UNIT_CONFIRM", "TRACKING_FACULTY_REVIEW",
                 "TRACKING_FACULTY_APPROVE", "TRACKING_ACADEMIC_RECORD",
                 "TRACKING_CRITERIA_LIST", "TRACKING_CRITERIA_SAVE",
                 "TRACKING_SCHEDULES_LIST", "TRACKING_SCHEDULE_CREATE", "TRACKING_SCHEDULE_UPDATE",
                 "TRACKING_LOGS_LIST", "TRACKING_LOG_CREATE", "TRACKING_LOG_UPDATE", "TRACKING_LOG_CONFIRM",
                 "TRACKING_EVALUATIONS_GET", "TRACKING_COMMENT_SAVE", "TRACKING_SCORE_SAVE",
                 "ACCOUNT_LIST", "ACCOUNT_CREATE", "ACCOUNT_UPDATE",
                 "STUDENT_LIST", "STUDENT_CREATE", "STUDENT_UPDATE",
                 "MANAGED_ORGANISATIONS" -> {
                if (workflowHandlers == null) {
                    throw new BusinessException("Dịch vụ Quy trình bàn giao chưa được kích hoạt.");
                }
                yield workflowHandlers.handle(actor, action, payload);
            }

            case "REPORT_EXPORT" -> {
                if (reportExportService == null) {
                    throw new BusinessException("Dịch vụ xuất báo cáo chưa được kích hoạt.");
                }
                Long rId = payload.has("roundId") && payload.get("roundId").isNumber() ? payload.get("roundId").asLong() : null;
                Long dId = payload.has("dossierId") && payload.get("dossierId").isNumber() ? payload.get("dossierId").asLong() : null;
                yield reportExportService.export(actor, text(payload, "type"), text(payload, "format"), rId, dId);
            }

            case "AUDIT_LOG_LIST" -> {
                var svc = auditLogService != null ? auditLogService
                        : (events instanceof vn.quanlythuctap.server.monitoring.MonitoringEngine me
                                ? new vn.quanlythuctap.server.monitoring.AuditLogService(me, null, null, null) : null);
                if (svc == null) {
                    throw new BusinessException("Dịch vụ nhật ký thao tác chưa được kích hoạt.");
                }
                yield svc.query(actor,
                        text(payload, "actor"),
                        text(payload, "category"),
                        text(payload, "fromDate"),
                        text(payload, "toDate"),
                        payload.path("page").asInt(0),
                        payload.path("pageSize").asInt(20));
            }

            case "EXECUTIVE_DASHBOARD" -> {
                if (dashboardService == null) {
                    throw new BusinessException("Dịch vụ bảng điều khiển chưa được kích hoạt.");
                }
                yield dashboardService.build(actor);
            }

            case "IMPORT_STUDENTS_EXCEL" -> {
                if (bulkImportService == null) throw new BusinessException("Dịch vụ nhập Excel chưa được kích hoạt.");
                yield bulkImportService.importStudents(actor, text(payload, "dataBase64"), payload.path("commit").asBoolean(false));
            }
            case "IMPORT_GRADES_EXCEL" -> {
                if (bulkImportService == null) throw new BusinessException("Dịch vụ nhập Excel chưa được kích hoạt.");
                yield bulkImportService.importGrades(actor, reqLong(payload, "roundId"), reqLong(payload, "revision"),
                        text(payload, "dataBase64"), payload.path("commit").asBoolean(false));
            }

            case "EMAIL_PREF_GET" -> {
                boolean en = emailNotificationService != null && emailNotificationService.isEnabled();
                boolean optedOut = emailNotificationService != null && emailNotificationService.isOptedOut(actor.accountId());
                yield Map.of("enabled", en, "optedOut", optedOut);
            }
            case "EMAIL_PREF_SET" -> {
                boolean optOut = payload.path("optOut").asBoolean(false);
                if (emailNotificationService != null) {
                    emailNotificationService.setOptOut(actor.accountId(), optOut);
                }
                yield Map.of("enabled", emailNotificationService != null && emailNotificationService.isEnabled(), "optedOut", optOut);
            }

            case "SESSIONS_LIST" -> {
                if (sessionStore == null) throw new BusinessException("Dịch vụ quản lý tài khoản chưa được kích hoạt.");
                long targetId = optLong(payload, "accountId", actor.accountId());
                if (targetId <= 0) targetId = actor.accountId();
                if (targetId != actor.accountId() && !"QUAN_TRI".equals(actor.role())) {
                    throw new BusinessException("Không có quyền quản trị tài khoản khác.");
                }
                List<vn.quanlythuctap.server.model.SessionStore.SessionInfo> items =
                        sessionStore.listActiveSessions(targetId, targetId == actor.accountId() ? token : "");
                yield Map.of("accountId", targetId, "count", items.size(), "items", items);
            }
            case "SESSION_REVOKE" -> {
                if (sessionStore == null) throw new BusinessException("Dịch vụ quản lý tài khoản chưa được kích hoạt.");
                long targetId = optLong(payload, "accountId", actor.accountId());
                if (targetId <= 0) targetId = actor.accountId();
                if (targetId != actor.accountId() && !"QUAN_TRI".equals(actor.role())) {
                    throw new BusinessException("Không có quyền quản trị tài khoản khác.");
                }
                String sessionId = text(payload, "sessionId");
                if (!vn.quanlythuctap.server.model.SessionStore.isValidSessionIdPrefix(sessionId)) {
                    throw new BusinessException("Mã định danh không hợp lệ (cần 8-16 ký tự hex).");
                }
                boolean revoked = sessionStore.revokeBySessionId(targetId, sessionId);
                if (targetId != actor.accountId()) {
                    events.onSecurityEvent("session-admin", "internal", actor.name(),
                            "ADMIN_SESSION_REVOKE targetAccountId=" + targetId + " sessionId=" + sessionId + " revoked=" + revoked,
                            "AUDIT");
                }
                yield Map.of("accountId", targetId, "sessionId", sessionId, "revoked", revoked);
            }
            case "SESSION_REVOKE_ALL" -> {
                if (sessionStore == null) throw new BusinessException("Dịch vụ quản lý tài khoản chưa được kích hoạt.");
                long targetId = optLong(payload, "accountId", actor.accountId());
                if (targetId <= 0) targetId = actor.accountId();
                if (targetId != actor.accountId() && !"QUAN_TRI".equals(actor.role())) {
                    throw new BusinessException("Không có quyền quản trị tài khoản khác.");
                }
                sessionStore.revokeAllForAccount(targetId);
                if (targetId != actor.accountId()) {
                    events.onSecurityEvent("session-admin", "internal", actor.name(),
                            "ADMIN_SESSION_REVOKE_ALL targetAccountId=" + targetId,
                            "AUDIT");
                }
                yield Map.of("accountId", targetId, "revokedAll", true);
            }

            case "OPS_METRICS" -> {
                if (!"QUAN_TRI".equals(actor.role())) {
                    throw new BusinessException("Không có quyền xem chỉ số vận hành hệ thống.");
                }
                Map<String, Object> res = new LinkedHashMap<>();
                res.put("serverTime", Instant.now().toString());
                res.put("serverVersion", SERVER_VERSION);
                res.put("activeConnections", sessionManager.onlineCount());
                res.put("totalClientsTracked", sessionManager.listAllClients().size());
                Runtime rt = Runtime.getRuntime();
                res.put("jvmMemoryUsedMb", (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));
                res.put("jvmMemoryMaxMb", rt.maxMemory() / (1024L * 1024L));
                res.put("jvmThreadCount", java.lang.management.ManagementFactory.getThreadMXBean().getThreadCount());
                res.put("dbPoolActiveConnections", DbMonitor.totalActivePoolConnections());
                res.put("dbPoolIdleConnections", DbMonitor.totalIdlePoolConnections());
                res.put("dbPoolPermitsAvailable", DbMonitor.availablePermits());
                if (events instanceof vn.quanlythuctap.server.monitoring.MonitoringEngine engine) {
                    res.put("metrics", engine.snapshot());
                }
                yield res;
            }

            default -> throw new BusinessException("UNSUPPORTED_ACTION:" + action);
        };
    }

    private DocumentService requireDocs() throws BusinessException {
        if (documentService == null) throw new BusinessException("Dịch vụ Văn bản chưa được kích hoạt.");
        return documentService;
    }

    private GradeService requireGrades() throws BusinessException {
        if (gradeService == null) throw new BusinessException("Dịch vụ Nhập điểm chưa được kích hoạt.");
        return gradeService;
    }

    private Response finish(
            String clientId,
            String reqId,
            String action,
            long accountId,
            String username,
            long startNs,
            Response response
    ) {
        long durationMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        if ("UNSUPPORTED_ACTION".equals(response.errorCode()) ||
                (response.message() != null && response.message().startsWith("UNSUPPORTED_ACTION:"))) {
            String raw = response.message().replace("UNSUPPORTED_ACTION:", "");
            response = Response.error(reqId, ErrorCode.UNSUPPORTED_ACTION, "Action không được hỗ trợ: " + raw);
        }
        sessionManager.recordRequest(clientId, action, reqId, durationMs, response.success(),
                response.success() ? "OK" : response.errorCode());
        events.onRequestCompleted(clientId, reqId, action, accountId, username, durationMs,
                response.success(), response.errorCode());
        return response;
    }

    private static ErrorCode classifyBusinessError(String message) {
        if (message == null) return ErrorCode.VALIDATION_ERROR;
        if (message.startsWith("UNSUPPORTED_ACTION:")) return ErrorCode.UNSUPPORTED_ACTION;
        String lower = message.toLowerCase();
        if (lower.contains("quá số lần")) {
            return ErrorCode.RATE_LIMITED;
        }
        if (lower.contains("hạn chế") || lower.contains("chỉ dành cho") || lower.contains("không có quyền") || lower.contains("quyền")) {
            return ErrorCode.FORBIDDEN;
        }
        if (lower.contains("đăng nhập") || lower.contains("phiên") || lower.contains("hết hạn")) {
            return ErrorCode.UNAUTHORIZED;
        }
        return ErrorCode.VALIDATION_ERROR;
    }

    private static long actorId(Session actor) {
        return actor == null ? 0L : actor.accountId();
    }

    private static String actorName(Session actor) {
        return actor == null ? null : actor.name();
    }

    private static String text(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return "";
        return node.get(field).asText("");
    }

    private static long reqLong(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            throw new IllegalArgumentException("Thiếu trường số bắt buộc: " + field);
        }
        return node.get(field).asLong();
    }

    private static long optLong(JsonNode node, String field, long fallback) {
        if (node == null || !node.has(field) || node.get(field).isNull()) return fallback;
        return node.get(field).asLong(fallback);
    }

    private static int reqInt(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            throw new IllegalArgumentException("Thiếu trường số nguyên bắt buộc: " + field);
        }
        return node.get(field).asInt();
    }

    private static boolean reqBool(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            throw new IllegalArgumentException("Thiếu trường boolean bắt buộc: " + field);
        }
        return node.get(field).asBoolean();
    }

    private static int parseIntEnv(String key, int fallback, int min) {
        String raw = System.getProperty(key, System.getenv(key));
        if (raw == null || raw.isBlank()) return fallback;
        try { return Math.max(min, Integer.parseInt(raw.trim())); } catch (NumberFormatException e) { return fallback; }
    }

    private static long parseLongEnv(String key, long fallback, long min) {
        String raw = System.getProperty(key, System.getenv(key));
        if (raw == null || raw.isBlank()) return fallback;
        try { return Math.max(min, Long.parseLong(raw.trim())); } catch (NumberFormatException e) { return fallback; }
    }

    private boolean allowHandshake(String remoteIp) {
        String key = (remoteIp == null || remoteIp.isBlank()) ? "unknown" : remoteIp.trim();
        long now = System.currentTimeMillis();
        long cutoff = now - 60_000L;
        java.util.Deque<Long> q = handshakeHits.computeIfAbsent(key, k -> new java.util.ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst() < cutoff) {
                q.pollFirst();
            }
            if (q.size() >= maxHandshakePerMinute) {
                return false;
            }
            q.addLast(now);
            return true;
        }
    }

    public static boolean isVersionAtLeast(String actual, String minimum) {
        int[] a = parseSemver(actual);
        int[] m = parseSemver(minimum);
        if (a == null || m == null) return false;
        for (int i = 0; i < 3; i++) {
            if (a[i] != m[i]) return a[i] > m[i];
        }
        return true;
    }

    private static int[] parseSemver(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String clean = raw.trim().split("[-+]")[0];
        String[] parts = clean.split("\\.");
        if (parts.length == 0 || parts.length > 3) return null;
        int[] nums = new int[3];
        try {
            for (int i = 0; i < parts.length; i++) {
                nums[i] = Integer.parseInt(parts[i]);
                if (nums[i] < 0) return null;
            }
            return nums;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
