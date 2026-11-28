package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.reports.OrganizationBalanceService;
import com.iamcesarcuellar.ledger.ledger.reports.OrganizationBalanceService.OrganizationBalance;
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

    @GetMapping
    @RequiresPermission(Permission.DASHBOARD_VIEW)
    public OrganizationBalance balance(ActiveOrganization active) {
        return balances.read(active);
    }
}
