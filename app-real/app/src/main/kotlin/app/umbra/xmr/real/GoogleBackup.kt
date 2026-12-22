package app.umbra.xmr.real

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Backup criptografado no Google Drive (pasta privada do app: appDataFolder).
 *
 * O login Google é OPCIONAL e serve só para guardar/restaurar o arquivo de
 * backup já cifrado no aparelho (ver Vault.encryptBackup). O Google nunca
 * recebe chave, frase ou saldo.
 *
 * Para ativar de verdade são necessárias credenciais OAuth criadas pelo
 * dono do projeto no Google Cloud (passo a passo em GOOGLE-SETUP.md):
 *  1. Projeto no Google Cloud + API do Google Drive ativada
 *  2. Tela de consentimento OAuth
 *  3. Credencial OAuth "Android" com package app.umbra.xmr.real + SHA-1 do app
 *  4. Credencial OAuth "Web" e o client ID colado em WEB_CLIENT_ID abaixo
 *
 * Enquanto WEB_CLIENT_ID estiver vazio, o app explica o que falta em vez
 * de simular um login.
 */
object GoogleConfig {
    /** Cole aqui o OAuth Client ID "Web" do Google Cloud (ver GOOGLE-SETUP.md). */
    const val WEB_CLIENT_ID: String = ""

    const val DRIVE_APPDATA_SCOPE = "https://www.googleapis.com/auth/drive.appdata"
    const val BACKUP_FILE_NAME = "umbra-xmr-backup.bin"

    fun isConfigured(): Boolean = WEB_CLIENT_ID.isNotBlank()
}

/** Cliente mínimo da API do Drive (appDataFolder) com token OAuth do usuário. */
class DriveBackupClient(private val accessToken: String) {

    private fun request(
        method: String,
        url: String,
        body: ByteArray? = null,
        contentType: String? = null
    ): Pair<Int, ByteArray> {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.setRequestProperty("Authorization", "Bearer $accessToken")
        conn.connectTimeout = 30_000
        conn.readTimeout = 60_000
        if (body != null) {
            conn.doOutput = true
            if (contentType != null) conn.setRequestProperty("Content-Type", contentType)
            conn.outputStream.use { it.write(body) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val bytes = stream?.readBytes() ?: ByteArray(0)
        conn.disconnect()
        return code to bytes
    }

    private fun findBackupFileId(): String? {
        val q = URLEncoder.encode("name='${GoogleConfig.BACKUP_FILE_NAME}'", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?spaces=appDataFolder&q=$q&fields=files(id,modifiedTime)"
        val (code, bytes) = request("GET", url)
        if (code !in 200..299) throw IllegalStateException("Drive listou erro $code")
        val files = JSONObject(String(bytes, Charsets.UTF_8)).optJSONArray("files")
        if (files == null || files.length() == 0) return null
        return files.getJSONObject(0).getString("id")
    }

    /** Envia (cria ou substitui) o backup cifrado. Retorna a data/hora do servidor. */
    fun uploadBackup(encrypted: ByteArray): String {
        val existingId = findBackupFileId()
        val metadata = JSONObject()
            .put("name", GoogleConfig.BACKUP_FILE_NAME)
            .apply { if (existingId == null) put("parents", org.json.JSONArray().put("appDataFolder")) }
        val boundary = "umbra-${System.currentTimeMillis()}"
        val body = buildMultipart(boundary, metadata.toString(), encrypted)
        val url = if (existingId == null) {
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=modifiedTime"
        } else {
            "https://www.googleapis.com/upload/drive/v3/files/$existingId?uploadType=multipart&fields=modifiedTime"
        }
        val method = if (existingId == null) "POST" else "PATCH"
        val (code, bytes) = request(method, url, body, "multipart/related; boundary=$boundary")
        if (code !in 200..299) {
            throw IllegalStateException("Upload do backup falhou ($code): ${String(bytes, Charsets.UTF_8).take(200)}")
        }
        return JSONObject(String(bytes, Charsets.UTF_8)).optString("modifiedTime", "")
    }

    /** Baixa o backup cifrado, ou null se não houver backup na conta. */
    fun downloadBackup(): ByteArray? {
        val id = findBackupFileId() ?: return null
        val (code, bytes) = request(
            "GET", "https://www.googleapis.com/drive/v3/files/$id?alt=media"
        )
        if (code !in 200..299) throw IllegalStateException("Download do backup falhou ($code)")
        return bytes
    }

    fun deleteBackup(): Boolean {
        val id = findBackupFileId() ?: return false
        val (code, _) = request("DELETE", "https://www.googleapis.com/drive/v3/files/$id")
        return code in 200..299
    }

    private fun buildMultipart(boundary: String, metadataJson: String, fileBytes: ByteArray): ByteArray {
        val head = ("--$boundary\r\n" +
            "Content-Type: application/json; charset=UTF-8\r\n\r\n" +
            metadataJson + "\r\n" +
            "--$boundary\r\n" +
            "Content-Type: application/octet-stream\r\n\r\n").toByteArray(Charsets.UTF_8)
        val tail = "\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8)
        return head + fileBytes + tail
    }
}
