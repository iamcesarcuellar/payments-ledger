package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.projection.ActivityQueries;
import com.iamcesarcuellar.ledger.ledger.projection.ActivityQueries.OrganizationActivity;
import io.swagger.v3.oas.annotations.Operation;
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

    @Operation(
            summary = "Reads the organization's activity by period, hour and day",
            description = "Reads, from the movements projection in one snapshot, what moved in each currency today, in "
                    + "the last 7 days and in the last 30 days, with a series by hour of the last 24 hours and by day "
                    + "of the last 30 days, in the time zone of the product's cutoffs. For each period, hour and "
                    + "day, it counts and adds up the payments received, returns, refunds, payouts requested and "
                    + "paid, and fees charged, and adds up the fees taken back, income, expenses and their result. "
                    + "The answer also says how far behind the ledger the projection is. Currencies are never added "
                    + "together.")
    @ApiProblems({})
    @GetMapping("/activity")
    @RequiresPermission(Permission.DASHBOARD_VIEW)
    public OrganizationActivity activity(ActiveOrganization active) {
        return activity.read(active);
    }
}
