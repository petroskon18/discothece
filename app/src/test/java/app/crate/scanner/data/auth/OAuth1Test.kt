package app.crate.scanner.data.auth

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuth1Test {
    @Test fun percentEncodesPerRfc3986() {
        assertEquals("crate-scanner%3A%2F%2Foauth", OAuth1.encode("crate-scanner://oauth"))
        assertEquals("a%20b%2Bc~_.-", OAuth1.encode("a b+c~_.-"))
        assertEquals("%C3%A9", OAuth1.encode("é"))
    }

    @Test fun plaintextSignatureIsSecretAmpersandTokenSecret() {
        assertEquals("cs&", OAuth1.signature("cs", null))
        assertEquals("cs&ts", OAuth1.signature("cs", "ts"))
    }

    @Test fun requestTokenHeaderHasCallbackAndNoToken() {
        val h = OAuth1.header("key", "secret", callback = "crate-scanner://oauth", nonce = "n1", timestamp = "1700000000")
        assertEquals(
            "OAuth oauth_consumer_key=\"key\", oauth_nonce=\"n1\", oauth_signature=\"secret%26\", " +
                "oauth_signature_method=\"PLAINTEXT\", oauth_timestamp=\"1700000000\", " +
                "oauth_callback=\"crate-scanner%3A%2F%2Foauth\", oauth_version=\"1.0\"",
            h,
        )
    }

    @Test fun accessTokenHeaderCarriesTokenVerifierAndBothSecrets() {
        val h = OAuth1.header("key", "secret", token = "rt", tokenSecret = "rts", verifier = "v", nonce = "n", timestamp = "1")
        assertTrue(h.contains("oauth_token=\"rt\""))
        assertTrue(h.contains("oauth_verifier=\"v\""))
        assertTrue(h.contains("oauth_signature=\"secret%26rts\""))
        assertFalse(h.contains("oauth_callback"))
    }

    @Test fun everyHeaderGetsAFreshNonce() {
        val creds = Credentials.OAuth("t", "s")
        assertNotEquals(creds.authorizationHeader("k", "c"), creds.authorizationHeader("k", "c"))
    }

    @Test fun personalTokenHeaderUnchanged() {
        assertEquals("Discogs token=abc", Credentials.PersonalToken("abc").authorizationHeader("k", "c"))
    }

    @Test fun parsesFormEncodedTokenResponse() {
        val f = OAuth1.parseForm("oauth_token=abc&oauth_token_secret=d%2Fe&oauth_callback_confirmed=true\n")
        assertEquals("abc", f["oauth_token"])
        assertEquals("d/e", f["oauth_token_secret"])
        assertEquals("true", f["oauth_callback_confirmed"])
    }

    @Test fun readsTheBrowserCallback() {
        assertEquals(OAuth1.Callback.Approved("t", "v"), OAuth1.parseCallback(mapOf("oauth_token" to "t", "oauth_verifier" to "v")))
        assertEquals(OAuth1.Callback.Denied, OAuth1.parseCallback(mapOf("denied" to "t")))
        assertEquals(OAuth1.Callback.Invalid, OAuth1.parseCallback(mapOf("oauth_token" to "t")))
        assertEquals(OAuth1.Callback.Invalid, OAuth1.parseCallback(emptyMap()))
    }

    @Test fun oauthCredentialsRoundTripThroughStorageJson() {
        val json = Json { ignoreUnknownKeys = true }
        val creds: Credentials = Credentials.OAuth("tok", "sec")
        val text = json.encodeToString(Credentials.serializer(), creds)
        assertEquals(creds, json.decodeFromString(Credentials.serializer(), text))
        // Tokens saved before phase 8 still load.
        assertEquals(Credentials.PersonalToken("x"), json.decodeFromString(Credentials.serializer(), """{"type":"token","token":"x"}"""))
    }
}
