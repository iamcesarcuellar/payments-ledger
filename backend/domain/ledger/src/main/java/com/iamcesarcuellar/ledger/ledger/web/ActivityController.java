package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.projection.ActivityQueries;
import com.iamcesarcuellar.ledger.ledger.projection.ActivityQueries.OrganizationActivity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The organization's activity (ADR 117), from the movements projection: today, the last seven and the last thirty days,
 * and a series by hour and by day, in the time zone of the product's cutoffs, by currency, with how far behind the
 * projection is.
 */
@RestController
@RequestMapping("/api/v1/movements")
public class ActivityController {

    private final ActivityQueries activity;

    public ActivityController(ActivityQueries activity) {
        this.activity = activity;
    }

    @GetMapping("/activity")
    @RequiresPermission(Permission.DASHBOARD_VIEW)
    public OrganizationActivity activity(ActiveOrganization active) {
        return activity.read(active);
    }
}
