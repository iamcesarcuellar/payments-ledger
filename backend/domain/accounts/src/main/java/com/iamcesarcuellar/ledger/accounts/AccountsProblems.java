package com.iamcesarcuellar.ledger.accounts;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/** The problems the accounts module reports. Each slug is documented in docs/api/problems.md. */
public final class AccountsProblems {

    public static final String ACCOUNT_NOT_FOUND = "account-not-found";
    public static final String WALLET_NOT_FOUND = "wallet-not-found";
    public static final String CURRENCY_NOT_SUPPORTED = "currency-not-supported";
    public static final String PARENT_ACCOUNT_NOT_FOUND = "parent-account-not-found";
    public static final String PARENT_NOT_A_GROUP = "parent-not-a-group";
    public static final String PARENT_RESERVED_FOR_WALLETS = "parent-reserved-for-wallets";
    public static final String PARENT_ACCOUNT_CLOSED = "parent-account-closed";
    public static final String ACCOUNT_CODE_TAKEN = "account-code-taken";
    public static final String ACCOUNT_HAS_ACTIVE_CHILDREN = "account-has-active-children";
    public static final String SYSTEM_ACCOUNT_LOCKED = "system-account-locked";
    public static final String WALLET_ACCOUNT_LOCKED = "wallet-account-locked";
    public static final String WALLET_ALREADY_EXISTS = "wallet-already-exists";
    public static final String HOLDER_KIND_MISMATCH = "holder-kind-mismatch";
    public static final String ACCOUNT_HAS_BALANCE = "account-has-balance";

    private AccountsProblems() {
    }

    public static ApiProblem accountNotFound() {
        return new ApiProblem(HttpStatus.NOT_FOUND, ACCOUNT_NOT_FOUND,
                "Account not found", "No account with that identifier exists in this organization.");
    }

    public static ApiProblem walletNotFound() {
        return new ApiProblem(HttpStatus.NOT_FOUND, WALLET_NOT_FOUND,
                "Wallet not found", "No wallet with that identifier exists in this organization.");
    }

    public static ApiProblem currencyNotSupported(String currency) {
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, CURRENCY_NOT_SUPPORTED,
                "Currency not supported", "The currency " + currency + " is not supported. List them at /api/v1/currencies.");
    }

    public static ApiProblem parentAccountNotFound() {
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, PARENT_ACCOUNT_NOT_FOUND,
                "Parent account not found", "The parent account does not exist in this organization.");
    }

    public static ApiProblem parentNotAGroup() {
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, PARENT_NOT_A_GROUP,
                "Parent is not a group", "Only group accounts have children; the parent is a posting account.");
    }

    public static ApiProblem parentReservedForWallets() {
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, PARENT_RESERVED_FOR_WALLETS,
                "Parent reserved for wallets", "Wallet groups hold only wallet accounts, which are created with their wallet.");
    }

    public static ApiProblem parentAccountClosed() {
        return new ApiProblem(HttpStatus.CONFLICT, PARENT_ACCOUNT_CLOSED,
                "Parent account closed", "The parent account is closed: reopen it first.");
    }

    public static ApiProblem accountCodeTaken(String code) {
        return new ApiProblem(HttpStatus.CONFLICT, ACCOUNT_CODE_TAKEN,
                "Account code taken", "Another account of this organization already uses the code " + code + ".");
    }

    public static ApiProblem accountHasActiveChildren() {
        return new ApiProblem(HttpStatus.CONFLICT, ACCOUNT_HAS_ACTIVE_CHILDREN,
                "Account has active children", "Close every account inside this group before closing the group.");
    }

    public static ApiProblem systemAccountLocked() {
        return new ApiProblem(HttpStatus.CONFLICT, SYSTEM_ACCOUNT_LOCKED,
                "System account", "System accounts belong to the starter chart: they cannot be renamed or closed.");
    }

    public static ApiProblem walletAccountLocked(UUID walletId) {
        return new ApiProblem(HttpStatus.CONFLICT, WALLET_ACCOUNT_LOCKED,
                "Wallet account", "This account belongs to a wallet: change it through /api/v1/wallets/" + walletId + ".")
                .with("walletId", walletId);
    }

    public static ApiProblem walletAlreadyExists(UUID walletId) {
        return new ApiProblem(HttpStatus.CONFLICT, WALLET_ALREADY_EXISTS,
                "Wallet already exists", "That holder already has a wallet in that currency: " + walletId + ".")
                .with("walletId", walletId);
    }

    /** Closing would hide money: a posting account or a wallet closes only at a zero balance. */
    public static ApiProblem accountHasBalance(UUID accountId, String currency, long balance) {
        return new ApiProblem(HttpStatus.CONFLICT, ACCOUNT_HAS_BALANCE,
                "Account has a balance", "The account holds a balance in " + currency
                        + ": move it to another account before closing this one.")
                .with("accountId", accountId)
                .with("currency", currency)
                .with("balance", balance);
    }

    public static ApiProblem holderKindMismatch(HolderKind existing) {
        return new ApiProblem(HttpStatus.CONFLICT, HOLDER_KIND_MISMATCH,
                "Holder kind mismatch", "That external reference belongs to a holder who is a " + existing.code() + ".")
                .with("holderKind", existing);
    }
}
