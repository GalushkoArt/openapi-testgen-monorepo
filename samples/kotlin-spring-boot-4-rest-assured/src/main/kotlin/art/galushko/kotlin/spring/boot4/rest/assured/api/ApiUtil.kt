package art.galushko.kotlin.spring.boot4.rest.assured.api

import jakarta.servlet.http.HttpServletResponse
import org.springframework.http.MediaType
import org.springframework.web.context.request.NativeWebRequest
import java.io.IOException
import java.nio.charset.StandardCharsets

object ApiUtil {

    @JvmStatic
    fun setExampleResponse(request: NativeWebRequest?, contentType: String?, example: String?) {
        if (request == null || example == null) {
            return
        }
        try {
            val resp: HttpServletResponse = request.getNativeResponse(HttpServletResponse::class.java) ?: return
            resp.contentType = contentType ?: MediaType.TEXT_PLAIN_VALUE
            val bytes = example.toByteArray(StandardCharsets.UTF_8)
            resp.setContentLength(bytes.size)
            val os = resp.outputStream
            os.write(bytes)
            os.flush()
        } catch (_: IOException) {
            // Best-effort only; safe to ignore in tests
        }
    }
}
