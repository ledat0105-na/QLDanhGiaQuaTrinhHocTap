package vn.quanlythuctap.server.theodoi;

import vn.quanlythuctap.server.model.WorkflowStore;

/** Pure Java factory creating TrackingStore without Spring configuration. */
public final class TrackingStores {
    private TrackingStores() {}

    public static TrackingStore demo(WorkflowStore workflowStore) {
        return new DemoTrackingDao(workflowStore);
    }

    public static TrackingStore mysql(String jdbcUrl, String jdbcUser, String jdbcPassword) {
        return new MysqlTrackingDao(jdbcUrl, jdbcUser, jdbcPassword);
    }
}
