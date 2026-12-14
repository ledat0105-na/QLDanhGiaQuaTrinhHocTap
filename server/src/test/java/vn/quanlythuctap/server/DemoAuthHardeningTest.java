package vn.quanlythuctap.server;

import org.junit.jupiter.api.BeforeEach;
import vn.quanlythuctap.server.model.AuthHardeningStore;
import vn.quanlythuctap.server.model.DemoAcademicCatalogStore;
import vn.quanlythuctap.server.model.DemoAuthHardeningStore;
import vn.quanlythuctap.server.model.DemoStore;
import vn.quanlythuctap.server.model.InMemorySessionStore;
import vn.quanlythuctap.server.model.SessionStore;
import vn.quanlythuctap.server.model.WorkflowStore;

import java.time.Clock;

/** Chạy bộ kiểm thử AuthHardeningTestBase trên DemoStore + DemoAuthHardeningStore + InMemorySessionStore. */
class DemoAuthHardeningTest extends AuthHardeningTestBase {
    private DemoStore store;

    @BeforeEach
    void setUp() {
        this.store = new DemoStore(new DemoAcademicCatalogStore());
    }

    @Override
    protected WorkflowStore workflowStore() {
        return store;
    }

    @Override
    protected AuthHardeningStore createAuthStore() {
        return new DemoAuthHardeningStore();
    }

    @Override
    protected SessionStore createSessionStore(Clock clock) {
        return new InMemorySessionStore(clock);
    }
}
