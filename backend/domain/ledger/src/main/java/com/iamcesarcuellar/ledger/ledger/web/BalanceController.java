package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.reports.OrganizationBalanceService;
import com.iamcesarcuellar.ledger.ledger.reports.OrganizationBalanceService.OrganizationBalance;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The organization's balance (ADR 114, 117): by purpose of its chart and currency, from the ledger in one snapshot, with
 * the accounting equation and the customer-funds indicator. Every figure is the balance an account or a group of the chart
 * shows, at the instant {@code asOf}; the trial balance until now reads the same balances.
 */
@RestController
@RequestMapping("/api/v1/balance")
public class BalanceController {

    private final OrganizationBalanceService balances;

    public BalanceController(OrganizationBalanceService balances) {
        this.balances = balances;
    }

    @Operation(
            summary = "Reads the organization's balance by purpose of its chart, per currency",
            description = "Reads the ledger's balances in one snapshot and answers, for each currency the"
                    + " organization's posting accounts are in, never added together: the position by purpose of the"
                    + " chart, the accounting equation with its numbers, and what is owed to customers against the"
                    + " money at the simulated instant-payment rail and the simulated bank. An equation that does not"
                    + " hold is shown as it is. It is a management view of the example chart, not a financial"
                    + " statement.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.DASHBOARD_VIEW)
    public OrganizationBalance balance(ActiveOrganization active) {
        return balances.read(active);
    }
}
