package com.example.capstone.data.remote

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * AI 서버(FastAPI, ai_service) 클라이언트.
 * 메인 스레드에서 부르면 NetworkOnMainThreadException — 반드시 Dispatchers.IO 등에서 호출.
 */
object AiClient {
    // 에뮬레이터: 10.0.2.2 (= 내 PC의 localhost)
    // 실제 폰: PC의 와이파이 IP (예: http://192.168.0.12:8000), 폰과 PC가 같은 와이파이여야 함
    //   → 그 경우 res/xml/network_security_config.xml 에도 해당 IP 추가 필요
    const val BASE_URL = "http://10.0.2.2:8000"

    private fun open(path: String) =
        (URL("$BASE_URL$path").openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 10000
        }

    private fun readResponse(conn: HttpURLConnection): JSONObject {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
        if (code !in 200..299) throw RuntimeException("서버 오류 $code: $text")
        return JSONObject(text)
    }

    private fun request(method: String, path: String): JSONObject {
        val conn = open(path).apply { requestMethod = method }
        try { return readResponse(conn) } finally { conn.disconnect() }
    }

    private fun get(path: String): JSONObject = request("GET", path)

    private fun post(path: String, body: JSONObject): JSONObject {
        val conn = open(path).apply {
            requestMethod = "POST"
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            return readResponse(conn)
        } finally {
            conn.disconnect()
        }
    }

    /** 서버 살아있는지 확인 */
    fun health(): JSONObject = get("/health")

    /** 전체 파이프라인 (이상 탐지 -> 운동 -> 분류). childId는 영문/숫자/_/- 만. 아이별 상태가 서버에 쌓인다. */
    fun predict(childId: String, window: JSONObject, baseline: JSONObject? = null): JSONObject {
        val body = JSONObject().put("child_id", childId).put("window", window)
        if (baseline != null) body.put("baseline", baseline)
        return post("/predict", body)
    }

    /** 3단계(분류)만. 연결 확인용. 상태를 저장하지 않는다. */
    fun classify(window: JSONObject, baseline: JSONObject? = null): JSONObject {
        val body = JSONObject().put("window", window)
        if (baseline != null) body.put("baseline", baseline)
        return post("/classify", body)
    }

    /** 이 아이가 모은 평소 윈도우 수와 현재 단계 */
    fun childInfo(childId: String): JSONObject = get("/children/$childId")

    /** 이 아이가 모은 평소 윈도우 삭제 (데모를 처음부터 다시 할 때) */
    fun resetChild(childId: String): JSONObject = request("DELETE", "/children/$childId")
}
