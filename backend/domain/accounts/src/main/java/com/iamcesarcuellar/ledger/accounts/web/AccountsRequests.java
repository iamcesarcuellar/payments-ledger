package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request bodies of the accounts endpoints. */
public final class AccountsRequests {

    private AccountsRequests() {}

    /**
     * An account of the organization's own, under a group of the chart. Its type is the parent's; its
     * code is the parent's code, a dot and a segment, such as {@code 5000.TRAVEL}. Posting accounts
     * need a currency; groups have none, and no balance constraint.
     */
    public record CreateAccountRequest(
            @NotNull UUID parentId,
            @NotBlank @Size(max = 64) String code,
            @NotBlank @Size(max = 120) String name,
            @NotNull AccountKind kind,
            @Size(max = 3) String currency,
            BalanceConstraint balanceConstraint) {}

    public record RenameAccountRequest(
            @NotBlank @Size(max = 120) String name) {}

    /**
     * A holder's identity document: CC, CE, NIT or PP and its number. A NIT carries its check digit after the
     * number (900123456-7); dots and spaces are left out.
     */
    public record DocumentRequest(
            @NotNull DocumentType type,
            @NotBlank @Size(max = 24) String number) {}

    /**
     * The holder of a new wallet. An existing holder is found by its reference; the name and the document are
     * used only for a new one.
     */
    public record HolderRequest(
            @NotNull HolderKind kind,
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 64) String externalReference,
            @Valid DocumentRequest document) {}

    public record CreateWalletRequest(
            @NotNull @Valid HolderRequest holder,
            @NotBlank @Size(min = 3, max = 3) String currency) {}
}
