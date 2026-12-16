package app.passkeychest

import app.passkeychest.provider.AssetLinks
import org.json.JSONArray
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssetLinksTest {
    private val fp = "AA:BB:CC:DD"
    private val statements = JSONArray("""
        [{"relation":["delegate_permission/common.handle_all_urls","delegate_permission/common.get_login_creds"],
          "target":{"namespace":"android_app","package_name":"com.bank.app","sha256_cert_fingerprints":["aa:bb:cc:dd"]}},
         {"relation":["delegate_permission/common.handle_all_urls"],
          "target":{"namespace":"android_app","package_name":"com.bank.links","sha256_cert_fingerprints":["$fp"]}},
         {"relation":["delegate_permission/common.get_login_creds"],
          "target":{"namespace":"web","site":"https://bank.example"}}]
    """).let { a -> (0 until a.length()).map { a.getJSONObject(it) } }

    @Test fun grantsListedAppWithLoginRelation() {
        assertTrue(AssetLinks.grants(statements, "com.bank.app", listOf(fp)))
    }

    @Test fun rejectsWrongCertWrongPackageOrMissingRelation() {
        assertFalse(AssetLinks.grants(statements, "com.bank.app", listOf("11:22")))
        assertFalse(AssetLinks.grants(statements, "com.evil.app", listOf(fp)))
        assertFalse(AssetLinks.grants(statements, "com.bank.links", listOf(fp))) // only handle_all_urls
        assertFalse(AssetLinks.grants(statements, "com.bank.app", listOf(fp, "11:22"))) // every signer must be listed
        assertFalse(AssetLinks.grants(statements, "com.bank.app", emptyList()))
    }
}
