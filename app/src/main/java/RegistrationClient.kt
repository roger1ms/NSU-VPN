package com.example.nsu_vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Адрес сервера-координатора. Позже уедет в ссылку-приглашение. */
const val SERVER_URL = "http://168.113.158.99:8000"

/** Ответ сервера на регистрацию устройства. */
data class RegistrationResult(
    val ip: String,
    val serverPublicKey: String,
    val endpoint: String,
    val obfuscation: Map<String, Int>
)

/** Сеть пользователя. */
data class NetworkInfo(
    val id: Int,
    val name: String,
    val subnet: String,
    /** true — сеть создана этим пользователем; false — чужая, к которой он подключился. */
    val mine: Boolean = true
)

data class PeerInfo(
    val name: String,
    val ip: String,
    val isOnline: Boolean
)

object RegistrationClient {

    /**
     * Общий HTTP-вызов. Тело запроса — JSON, ответ — строка.
     * Не-2xx код превращаем в исключение вместе с телом ошибки.
     */
    private suspend fun call(path: String, method: String = "GET", body: JSONObject? = null): String =
        withContext(Dispatchers.IO) {
            val connection = (URL("$SERVER_URL$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 8000
                readTimeout = 8000
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
            }

            try {
                if (body != null) {
                    connection.outputStream.use { it.write(body.toString().toByteArray()) }
                }

                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: ""

                if (code !in 200..299) {
                    throw RuntimeException("HTTP $code: $text")
                }
                text
            } finally {
                connection.disconnect()
            }
        }

    /** Регистрация пользователя. Возвращает его id. */
    suspend fun signup(username: String, password: String): Int {
        val body = JSONObject().put("username", username).put("password", password)
        return JSONObject(call("/signup", "POST", body)).getInt("id")
    }

    /** Вход. Возвращает id пользователя. */
    suspend fun login(username: String, password: String): Int {
        val body = JSONObject().put("username", username).put("password", password)
        return JSONObject(call("/login", "POST", body)).getInt("id")
    }

    /** Создать сеть. */
    suspend fun createNetwork(userId: Int, name: String): NetworkInfo {
        val body = JSONObject().put("user_id", userId).put("name", name)
        return parseNetwork(JSONObject(call("/networks", "POST", body)))
    }

    /**
     * Все сети пользователя: свои + те, куда он подключился.
     *
     * @param publicKey ключ устройства: по нему сервер находит чужие сети с нашим устройством.
     */
    suspend fun listNetworks(userId: Int, publicKey: String): List<NetworkInfo> {
        val encoded = URLEncoder.encode(publicKey, "UTF-8")
        val array = JSONArray(call("/networks?user_id=$userId&public_key=$encoded"))
        return (0 until array.length()).map { parseNetwork(array.getJSONObject(it)) }
    }

    /** Одна сеть по id — чтобы показать её имя перед подключением. */
    suspend fun getNetwork(networkId: Int): NetworkInfo =
        parseNetwork(JSONObject(call("/networks/$networkId")))

    /** Удалить сеть вместе с её устройствами. */
    suspend fun deleteNetwork(networkId: Int) {
        call("/networks/$networkId", "DELETE")
    }

    /**
     * Выйти из сети: убрать своё устройство из неё.
     * Сеть при этом остаётся — её удаляет только владелец.
     */
    suspend fun leave(publicKey: String) {
        val body = JSONObject().put("public_key", publicKey)
        call("/leave", "POST", body)
    }

    /** Поставить устройство в сеть. Возвращает всё, что нужно для сборки туннеля. */
    suspend fun register(networkId: Int, name: String, publicKey: String): RegistrationResult {
        val body = JSONObject()
            .put("network_id", networkId)
            .put("name", name)
            .put("public_key", publicKey)

        val json = JSONObject(call("/register", "POST", body))

        // Обфускация приходит словарём: {"jc":3, "jmin":40, ...}
        val obf = json.getJSONObject("obfuscation")
        val obfuscation = obf.keys().asSequence().associateWith { obf.getInt(it) }

        return RegistrationResult(
            ip = json.getString("ip"),
            serverPublicKey = json.getString("server_public_key"),
            endpoint = json.getString("endpoint"),
            obfuscation = obfuscation
        )
    }

    /**
     * Устройства сети. Заодно отмечает это устройство «онлайн».
     * Ключ кодируем через URLEncoder: в base64 есть «+» и «=»,
     * а «+» в query-строке превратился бы в пробел.
     */
    suspend fun listPeers(networkId: Int, publicKey: String): List<PeerInfo> {
        val encoded = URLEncoder.encode(publicKey, "UTF-8")
        val array = JSONArray(call("/peers?network_id=$networkId&public_key=$encoded"))
        return (0 until array.length()).map {
            val item = array.getJSONObject(it)
            PeerInfo(
                name = item.getString("name"),
                ip = item.getString("ip"),
                isOnline = item.getString("status") == "online"
            )
        }
    }

    private fun parseNetwork(json: JSONObject) = NetworkInfo(
        id = json.getInt("id"),
        name = json.getString("name"),
        subnet = json.getString("subnet"),
        mine = json.optBoolean("mine", true)
    )
}
