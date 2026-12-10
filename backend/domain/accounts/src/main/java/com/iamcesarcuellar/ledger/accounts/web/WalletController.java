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
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
    @Operation(
            summary = "Lists the organization's wallets",
            description = "Lists the organization's wallets, newest first, each with its holder and its ledger"
                    + " account with its balance. The filters combine: a wallet must match every filter given.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.WALLETS_VIEW)
    public WalletPageResponse list(
            ActiveOrganization active,
            @Parameter(
                            description = "Only the wallets whose holder has this kind: `customer` or `merchant`.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"customer", "merchant"}))
                    @RequestParam(required = false)
                    String holderKind,
            @Parameter(
                            description = "Only the wallets in this currency, by its ISO 4217 code: three letters, in"
                                    + " upper or lower case.")
                    @RequestParam(required = false)
                    String currency,
            @Parameter(
                            description = "Only the wallets whose account has this status: `active` or `closed`.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"active", "closed"}))
                    @RequestParam(required = false)
                    String status,
            @Parameter(
                            description = "Only the wallets whose holder's name or external reference contains this"
                                    + " text, whatever its case. At most 100 characters after surrounding spaces are"
                                    + " dropped.")
                    @RequestParam(required = false)
                    String q,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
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

    @Operation(
            summary = "Reads a wallet, with its holder and its account",
            description = "Reads one wallet of the organization, with its holder and its ledger account with its"
                    + " balance. The holder's document number comes masked.")
    @ApiProblems({"wallet-not-found"})
    @GetMapping("/{walletId}")
    @RequiresPermission(Permission.WALLETS_VIEW)
    public WalletResponse get(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId) {
        return WalletResponse.of(wallets.get(active, walletId));
    }

    /**
     * Creates the wallet and its ledger account. Asking again for the same holder (found by its
     * reference; one of another kind answers holder-kind-mismatch) and currency answers 409
     * wallet-already-exists with the existing wallet's identifier;
     * a retry with the same Idempotency-Key answers the first response again.
     */
    @Operation(
            summary = "Creates a wallet and its ledger account for a holder",
            description = "Creates a wallet in one currency for a holder, with its ledger account: a posting"
                    + " liability under the customer wallets group or the merchant wallets group, by the holder's kind,"
                    + " named after the holder, whose balance may not go below zero. The holder with the given external reference gets the wallet and must be of the"
                    + " given kind; when no holder has the reference, a new one is created with the given name and"
                    + " document. A holder has at most one wallet per currency. Answers 201 with the created wallet.")
    @ApiProblems({
        "holder-document-taken",
        "holder-kind-mismatch",
        "wallet-already-exists",
        "document-invalid",
        "currency-not-supported"
    })
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public ResponseEntity<WalletResponse> create(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody CreateWalletRequest body) {
        DocumentRequest document = body.holder().document();
        HolderDocument holderDocument = document == null
                ? null
                : HolderDocument.of(document.type(), document.number(), "#/holder/document/number");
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
    @Operation(
            summary = "Gives a wallet's holder an identity document",
            description = "Gives the wallet's holder its identity document, once; the document belongs to the"
                    + " holder, so every wallet of the holder shows it. Giving the same document again changes"
                    + " nothing; a different one is refused, and so is a document another holder of the"
                    + " organization has. Answers the wallet, with the document's number masked.")
    @ApiProblems({"wallet-not-found", "holder-document-already-set", "holder-document-taken", "document-invalid"})
    @PutMapping("/{walletId}/holder/document")
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public WalletResponse setHolderDocument(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId,
            @Valid @RequestBody DocumentRequest body) {
        return WalletResponse.of(
                wallets.setHolderDocument(active, walletId, HolderDocument.of(body.type(), body.number())));
    }

    @Operation(
            summary = "Closes a wallet",
            description = "Closes the wallet's ledger account, only at a zero balance, so that it takes no new"
                    + " entries; the wallet is kept and can be reopened, and its payment keys are left as they are."
                    + " Closing a closed wallet changes nothing.")
    @ApiProblems({"wallet-not-found", "account-has-balance"})
    @PostMapping("/{walletId}/close")
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public WalletResponse close(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId) {
        return WalletResponse.of(wallets.close(active, walletId));
    }

    @Operation(
            summary = "Reopens a closed wallet",
            description = "Reopens the wallet's ledger account, so that it takes entries again. Reopening an active"
                    + " wallet changes nothing.")
    @ApiProblems({"wallet-not-found"})
    @PostMapping("/{walletId}/reopen")
    @RequiresPermission(Permission.WALLETS_MANAGE)
    public WalletResponse reopen(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId) {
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
