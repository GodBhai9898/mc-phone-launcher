package com.yourname.mclauncher

import org.json.JSONArray
import org.json.JSONObject

/** A saved launcher account: offline or Microsoft. */
data class Account(
    val type: String,        // "offline" | "microsoft"
    val username: String,
    val uuid: String,        // dashed UUID (MS) or offline format
    val token: String,       // access token (MS) or "0"
    val refreshToken: String? = null
) {
    val prettyUuid get() = uuid.replace("-", "")
}

/** Persists accounts to filesDir/accounts.json. */
class AccountStore(private val file: java.io.File) {

    fun load(): MutableList<Account> {
        if (!file.exists()) return mutableListOf()
        val out = mutableListOf<Account>()
        val arr = JSONArray(file.readText())
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out.add(Account(o.getString("type"), o.getString("username"),
                o.getString("uuid"), o.getString("token"),
                if (o.isNull("refreshToken")) null else o.getString("refreshToken")))
        }
        return out
    }

    fun save(accounts: List<Account>) {
        val arr = JSONArray()
        for (a in accounts) {
            arr.put(JSONObject().apply {
                put("type", a.type); put("username", a.username)
                put("uuid", a.uuid); put("token", a.token)
                put("refreshToken", a.refreshToken ?: JSONObject.NULL)
            })
        }
        file.writeText(arr.toString(2))
    }
}

/** Full Microsoft account flow via OAuth device code -> XBL -> XSTS -> Minecraft.
 *
 *  Requires your own Azure app registration with "Xbox Live sign in" delegated
 *  permission and mobile/desktop app redirect enabled. See README.
 */
object MicrosoftAuth {

    const val CLIENT_ID = "REPLACE_WITH_YOUR_AZURE_CLIENT_ID"
    private const val DEVICE_CODE_URL =
        "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
    private const val TOKEN_URL =
        "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"

    data class DeviceCode(val userCode: String, val verificationUrl: String,
                          val deviceCode: String, val intervalSeconds: Int)

    fun requestDeviceCode(): DeviceCode {
        val body = Net.postForm(DEVICE_CODE_URL,
            "client_id=" + CLIENT_ID + "&scope=" +
            java.net.URLEncoder.encode("XboxLive.signin offline_access", "UTF-8"))
        val j = JSONObject(body)
        return DeviceCode(j.getString("user_code"), j.getString("verification_url"),
            j.getString("device_code"), j.optInt("interval", 5))
    }

    /** Polls for the device-code grant. Returns the access token or throws. */
    fun pollToken(deviceCode: String, intervalSeconds: Int,
                  timeoutSeconds: Int = 300): String {
        val deadline = System.currentTimeMillis() + timeoutSeconds * 1000L
        var wait = Math.max(intervalSeconds, 1) * 1000L
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(wait)
            val body = Net.postForm(TOKEN_URL,
                "client_id=" + CLIENT_ID +
                "&grant_type=urn:ietf:params:oauth:grant-type:device_code" +
                "&device_code=" + java.net.URLEncoder.encode(deviceCode, "UTF-8"))
            val j = JSONObject(body)
            if (j.has("access_token")) return j.getString("access_token")
            val err = j.optString("error")
            if (err == "authorization_pending" || err == "slow_down") {
                if (err == "slow_down") wait += 1000
                continue
            }
            error("Microsoft login failed: $err")
        }
        error("Microsoft login timed out.")
    }

    /** Full chain: MS access token -> Account. Network-heavy; call off the UI thread. */
    fun completeLogin(rpt: String): Account {
        // 1. Xbox Live auth
        val xbl = JSONObject(Net.post("https://user.auth.xboxlive.com/user/authenticate",
            """{"Properties":{"AuthMethod":"RPS","SiteName":"user.auth.xboxlive.com","RpsTicket":"d=$rpt"},"RelyingParty":"http://auth.xboxlive.com","TokenType":"JWT"}"""))
        val xblToken = xbl.getString("Token")
        val xui = xbl.getJSONObject("DisplayClaims").getJSONArray("xui")
            .getJSONObject(0).getString("uhs")

        // 2. XSTS
        val xsts = JSONObject(Net.post("https://xsts.auth.xboxlive.com/xsts/authorize",
            """{"Properties":{"SandboxId":"RETAIL","UserTokens":["$xblToken"]},"RelyingParty":"rp://api.minecraftservices.com/","TokenType":"JWT"}"""))
        val xstsToken = xsts.getString("Token")
        val xstsXui = xsts.getJSONObject("DisplayClaims").getJSONArray("xui")
            .getJSONObject(0)
        val userHash = xstsXui.getString("uhs")

        // 3. Minecraft session
        val mc = JSONObject(Net.post(
            "https://api.minecraftservices.com/authentication/login_with_xbox",
            """{"identityToken":"XBL3.0=x;$xui;$userHash"}"""))
        val accessToken = mc.getString("access_token")

        // 4. Profile
        val profile = JSONObject(Net.get(
            "https://api.minecraftservices.com/minecraft/profile", bearer = accessToken))
        return Account("microsoft", profile.getString("name"),
            profile.getString("id"), accessToken, null)
    }
}
