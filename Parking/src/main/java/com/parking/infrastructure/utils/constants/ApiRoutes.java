package com.parking.infrastructure.utils.constants;

/**
 * REST routes, relative to the context path ({@code /pk/api}).
 */
public final class ApiRoutes {

    public static final String AUTH = "/auth";
    public static final String LOGIN = "/login";
    public static final String LOGOUT = "/logout";
    public static final String CURRENT_USER = "/me";

    public static final String USERS = "/users";
    public static final String USER_BY_ID = "/{userId}";
    public static final String USER_STATUS = "/{userId}/status";

    public static final String SPACES = "/spaces";
    public static final String SPACE_STATUS = "/{spaceId}/status";
    public static final String SPACES_AVAILABILITY = "/availability";
    public static final String SPACES_OCCUPANCY = "/occupancy";
    public static final String SPACES_STREAM = "/stream";

    public static final String ENTRIES = "/entries";
    public static final String ENTRIES_RECOGNIZE = "/recognize";
    public static final String ENTRIES_EXIT = "/exit";
    public static final String ENTRIES_EXIT_CAMERA = "/exit/camera";
    public static final String ENTRIES_ACTIVE = "/active";
    public static final String ENTRY_CANCEL = "/{entryId}/cancel";
    public static final String ENTRIES_VEHICLE_STATUS = "/vehicle-status/{plate}";

    public static final String BACKUPS = "/backups";
    public static final String BACKUP_BY_NAME = "/{fileName}";
    public static final String BACKUP_RESTORE = "/{fileName}/restore";

    public static final String RATES = "/rates";
    public static final String RATES_BY_VEHICLE_TYPE = "/{vehicleType}";
    public static final String RATES_NIGHT_RANGE = "/night-range";
    public static final String RATES_MINIMUM_CHARGE = "/minimum-charge";
    public static final String RATES_HOLIDAYS = "/holidays";
    public static final String RATES_HOLIDAY_BY_DATE = "/holidays/{date}";

    public static final String PAYMENTS = "/payments";
    public static final String PAYMENT_BY_ID = "/{paymentId}";
    public static final String PAYMENT_RECEIPT = "/{paymentId}/receipt";
    public static final String PAYMENT_VOID = "/{paymentId}/void";

    public static final String AUDIT_LOG = "/audit-log";

    public static final String SHIFTS = "/shifts";
    public static final String SHIFTS_CURRENT = "/current";
    public static final String SHIFTS_CURRENT_CLOSE = "/current/close";
    public static final String SHIFT_CLOSURES = "/closures";
    public static final String SHIFT_CLOSURE_BY_ID = "/closures/{closureId}";
    public static final String SHIFT_CLOSURE_EXPORT = "/closures/{closureId}/export";

    public static final String REPORTS = "/reports";
    public static final String REPORTS_INCOME = "/income";
    public static final String REPORTS_VEHICLES = "/vehicles";
    public static final String REPORTS_OCCUPANCY = "/occupancy";
    public static final String REPORTS_INCOME_EXPORT = "/income/export";
    public static final String REPORTS_VEHICLES_EXPORT = "/vehicles/export";
    public static final String REPORTS_OCCUPANCY_EXPORT = "/occupancy/export";

    private ApiRoutes() {
    }
}
