package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The box that seals the secrets the product must read back whole (ADR 173): AES-256-GCM with a fresh nonce for every
 * value, bound to the place it is kept in, under the active key of a list whose every key opens. A value moved to
 * another row or column, altered, or sealed under a key no longer configured does not open, and no failure says anything
 * of the value or of a key.
 */
@Tag("security")
class SecretBoxTest {

    private static final String KEY_A = key("synthetic key of the tests: a 32");
    private static final String KEY_B = key("synthetic key of the tests: b 32");
    private static final String PLAIN = "whsec_synthetic-secret-of-the-tests";
    private static final String PLACE = "webhooks.endpoints.secret:019ac7a0-0000-7000-8000-000000000001";

    private static String key(String thirtyTwoBytes) {
        return Base64.getEncoder().encodeToString(thirtyTwoBytes.getBytes(StandardCharsets.US_ASCII));
    }

    private static SecretBox box(String active, String... keys) {
        return SecretBox.of(SecretBox.parse(String.join(",", keys)), active);
    }

    @Test
    void aSealedValueOpensForItsPlaceOnlyAndNeverShowsTheValue() {
        SecretBox box = box("a-1", "a-1:" + KEY_A);
        String sealed = box.seal(PLAIN, PLACE);
        assertThat(sealed)
                .startsWith("v1.a-1.")
                .doesNotContain(PLAIN)
                .matches("^v1\\.[a-z0-9][a-z0-9-]{0,31}\\.[A-Za-z0-9_-]{38,}$");
        assertThat(SecretBox.isSealed(sealed)).isTrue();
        assertThat(SecretBox.isSealed(PLAIN)).isFalse();
        assertThat(box.open(sealed, PLACE)).isEqualTo(PLAIN);
        assertThatThrownBy(() -> box.open(sealed, "webhooks.endpoints.secret:019ac7a0-0000-7000-8000-000000000002"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A secret of webhooks.endpoints.secret does not open");
        assertThatThrownBy(
                        () -> box.open(sealed, "payments.rail_keys.signing_key:019ac7a0-0000-7000-8000-000000000001"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining(PLAIN);
    }

    @Test
    void everySealingDiffersAndAnAlteredValueDoesNotOpen() {
        SecretBox box = box("a-1", "a-1:" + KEY_A);
        Set<String> sealings = new HashSet<>();
        for (int i = 0; i < 50; i++) {
            sealings.add(box.seal(PLAIN, PLACE));
        }
        assertThat(sealings).hasSize(50);
        String sealed = box.seal(PLAIN, PLACE);
        int middle = sealed.length() - 20;
        String altered =
                sealed.substring(0, middle) + (sealed.charAt(middle) == 'A' ? 'B' : 'A') + sealed.substring(middle + 1);
        assertThatThrownBy(() -> box.open(altered, PLACE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A secret of webhooks.endpoints.secret does not open");
        assertThatThrownBy(() -> box.open(sealed.replace("v1.a-1.", "v1.a-1.AAAA"), PLACE))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> box.open(PLAIN, PLACE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("A secret of webhooks.endpoints.secret is not sealed");
    }

    @Test
    void aRotationAddsAKeyMakesItActiveAndEveryOldValueStillOpens() {
        SecretBox before = box("a-1", "a-1:" + KEY_A);
        String old = before.seal(PLAIN, PLACE);
        SecretBox during = box("b-2", "a-1:" + KEY_A, "b-2:" + KEY_B);
        assertThat(during.open(old, PLACE)).isEqualTo(PLAIN);
        assertThat(during.sealedWithActiveKey(old)).isFalse();
        String resealed = during.seal(during.open(old, PLACE), PLACE);
        assertThat(SecretBox.keyOf(resealed)).isEqualTo("b-2");
        assertThat(during.sealedWithActiveKey(resealed)).isTrue();
        SecretBox after = box("b-2", "b-2:" + KEY_B);
        assertThat(after.open(resealed, PLACE)).isEqualTo(PLAIN);
        assertThatThrownBy(() -> after.open(old, PLACE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(
                        "A secret of webhooks.endpoints.secret was sealed with the key a-1, which is not configured");
    }

    @Test
    void aWrongListOfKeysStopsTheStartAndNamesNoKey() {
        for (Runnable wrong : List.<Runnable>of(
                () -> box("a-1"),
                () -> box("b-2", "a-1:" + KEY_A),
                () -> box("a-1", "a-1:" + KEY_A, "a-1:" + KEY_B),
                () -> box("A-1", "A-1:" + KEY_A),
                () -> box("a-1", "a-1:" + key("thirty-one bytes, one too few..")),
                () -> box("a-1", "a-1:not base64 at all!"),
                () -> box("a-1", "a-1"))) {
            assertThatThrownBy(wrong::run)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageNotContaining(KEY_A)
                    .hasMessageNotContaining(KEY_B);
        }
        assertThat(new SecretBox.Key("a-1", KEY_A).toString()).doesNotContain(KEY_A);
    }
}
