package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.HolderDocument;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.internal.WalletFilter;
import com.iamcesarcuellar.ledger.accounts.internal.WalletService;
import com.iamcesarcuellar.ledger.accounts.internal.WalletService.NewWallet;
import com.iamcesarcuellar.ledger.accounts.internal.WalletService.WalletPage;
import com.iamcesarcuellar.ledger.accounts.internal.WalletService.WalletWithBalance;
import com.iamcesarcuellar.ledger.accounts.web.AccountsRequests.CreateWalletRequest;
import com.iamcesarcuellar.ledger.accounts.web.AccountsRequests.DocumentRequest;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.WalletPageResponse;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.WalletResponse;
import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Wallets of the active organization, each with its holder and its ledger account, and that account's balance. */
@RestController
@RequestMapping("/api/v1/wallets")
public class WalletController {

    private static final int MAX_LIMIT = 200;
    private static final int MAX_SEARCH_LENGTH = 100;

    private final WalletService wallets;
    private final Idempotency idempotency;

    public WalletController(WalletService wallets, Idempotency idempotency) {
        this.wallets = wallets;
        this.idempotency = idempotency;
    }

    /**
     * Newest first, paged by cursor. Filters combine: {@code holderKind} (customer, merchant),
     * {@code currency}, {@code status} (active, closed) and {@code q}, searched inside the holder's
     * name and external reference.
     */
    @GetMapping
    @RequiresPermission(Permission.WALLETS_VIEW)
    public WalletPageResponse list(
            ActiveOrganization active,
            @RequestParam(required = false) String holderKind,
            @RequestParam(required = false) String currency,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        WalletFilter filter = new WalletFilter(
                code("holderKind", holderKind, HolderKind::fromCode),
                currency(currency),
                code("status", status, AccountStatus::fromCode),
                search(q));
        UUID after = blank(cursor) ? null : WalletCursor.decode(cursor);
        WalletPage page = wallets.list(active, filter, after, limit);
        return new WalletPageResponse(
                page.items().stream().map(WalletResponse::of).toList(),
                page.nextAfter() == null ? null : WalletCursor.encode(page.nextAfter()));
    }

    @GetMapping("/{walletId}")
    @RequiresPermission(Permission.WALLETS_VIEW)
    public WalletResponse get(ActiveOrganization active, @PathVariable UUID walletId) {
        return WalletResponse.of(wallets.get(active, walletId));
    }

    /**
     * Creates the wallet and its ledger account. Asking again for the same holder (kind and
     * reference) and currency answers 409 wallet-already-exists with the existing wallet's identifier;
     * a retry with the same Idempotency-Key answers the first response again.
     */
    @PostMapping
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public ResponseEntity<WalletResponse> create(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody CreateWalletRequest body) {
        DocumentRequest document = body.holder().document();
        HolderDocument holderDocument = document == null ? null : HolderDocument.of(document.type(), document.number());
        return idempotency.execute(
                idempotencyKey, IdempotencyScope.organization(active.organizationId()), active.actorId(), () -> {
                    WalletWithBalance wallet = wallets.create(
                            active,
                            new NewWallet(
                                    body.holder().kind(),
                                    body.holder().name(),
                                    body.holder().externalReference(),
                                    body.currency(),
                                    holderDocument));
                    return ResponseEntity.created(URI.create(
                                    "/api/v1/wallets/" + wallet.wallet().id()))
                            .body(WalletResponse.of(wallet));
                });
    }

    /**
     * Gives the wallet's holder its identity document, once: the same document again answers the wallet as it
     * is; another document is 409 holder-document-already-set, and one that another holder has is 409
     * holder-document-taken. A NIT's check digit must be the DIAN's (422 document-invalid otherwise).
     */
    @PutMapping("/{walletId}/holder/document")
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public WalletResponse setHolderDocument(
            ActiveOrganization active, @PathVariable UUID walletId, @Valid @RequestBody DocumentRequest body) {
        return WalletResponse.of(
                wallets.setHolderDocument(active, walletId, HolderDocument.of(body.type(), body.number())));
    }

    @PostMapping("/{walletId}/close")
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public WalletResponse close(ActiveOrganization active, @PathVariable UUID walletId) {
        return WalletResponse.of(wallets.close(active, walletId));
    }

    @PostMapping("/{walletId}/reopen")
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public WalletResponse reopen(ActiveOrganization active, @PathVariable UUID walletId) {
        return WalletResponse.of(wallets.reopen(active, walletId));
    }

    private static <T> T code(String parameter, String value, Function<String, T> parser) {
        if (blank(value)) {
            return null;
        }
        try {
            return parser.apply(value.strip());
        } catch (IllegalArgumentException unknown) {
            throw CommonProblems.invalidParameter(
                    parameter, "The value of " + parameter + " is not one of the documented codes.");
        }
    }

    private static String currency(String value) {
        if (blank(value)) {
            return null;
        }
        String code = value.strip().toUpperCase(Locale.ROOT);
        if (!code.matches("[A-Z]{3}")) {
            throw CommonProblems.invalidParameter(
                    "currency", "A currency is a three-letter ISO 4217 code, such as COP.");
        }
        return code;
    }

    private static String search(String value) {
        if (blank(value)) {
            return null;
        }
        String text = value.strip();
        if (text.length() > MAX_SEARCH_LENGTH) {
            throw CommonProblems.invalidParameter(
                    "q", "The search text may take at most " + MAX_SEARCH_LENGTH + " characters.");
        }
        return text;
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
