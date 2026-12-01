package com.thsvkd.commute

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.runBlocking

/** 설정 한 장. 집 좌표와 반경, 마감 시각, 텔레그램 봇을 넣고 저장하면 지오펜스를 건다. */
class MainActivity : Activity() {

    private lateinit var lat: EditText
    private lateinit var lng: EditText
    private lateinit var radius: EditText
    private lateinit var deadline: EditText
    private lateinit var token: EditText
    private lateinit var chatId: EditText
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        val pad = (16 * resources.displayMetrics.density).toInt()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        fun label(text: String) = column.addView(TextView(this).apply { this.text = text; setPadding(0, pad, 0, 0) })
        fun field(hint: String, value: String?, type: Int): EditText =
            EditText(this).apply {
                this.hint = hint
                setText(value.orEmpty())
                // isSingleLine 이 비밀번호 가림을 덮어쓰므로 inputType 을 나중에 준다.
                isSingleLine = true
                inputType = type
            }.also { column.addView(it) }

        val decimal = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        label("집 위치 (이 반경을 벗어나면 출발로 봅니다)")
        lat = field("위도 예: 37.2xxxxx", prefs.raw("lat"), decimal)
        lng = field("경도 예: 127.4xxxxx", prefs.raw("lng"), decimal)
        column.addView(Button(this).apply {
            text = "지금 서 있는 곳으로 채우기"
            setOnClickListener { fillCurrentLocation() }
        })
        label("반경 (미터)")
        radius = field("150", prefs.rawInt("radiusM", 150).toString(), InputType.TYPE_CLASS_NUMBER)
        label("집 출발 마감 (이 분까지 나서면 성공)")
        deadline = field("08:45", hhmm(prefs.rawInt("deadline", 8 * 60 + 45)), InputType.TYPE_CLASS_DATETIME)
        label("텔레그램 봇 토큰")
        token = field("123456:ABC...", prefs.raw("token"), InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        label("텔레그램 채팅 ID")
        chatId = field("-100...", prefs.raw("chatId"), InputType.TYPE_CLASS_TEXT)
        column.addView(Button(this).apply {
            text = "저장하고 확인 메시지 보내기"
            setOnClickListener { save() }
        })
        column.addView(Button(this).apply {
            text = "출발 테스트 보내기"
            setOnClickListener { sendArrivalTest() }
        })
        status = TextView(this).apply { setPadding(0, pad, 0, 0) }
        column.addView(status)

        val root = ScrollView(this).apply { addView(column) }
        // targetSdk 35부터 화면이 상태 표시줄 밑까지 그려지므로 시스템 영역과 키보드만큼 띄운다.
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
            v.setPadding(pad + bars.left, pad + bars.top, pad + bars.right, pad + bars.bottom)
            insets
        }
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        showStatus(null)
    }

    private fun showStatus(extra: String?) {
        val watching = registerGeofence(this)
        status.text = buildString {
            // 전송 결과를 먼저 보여 준다. 실패했는데 "감시 중"만 눈에 들어오면 성공으로 착각한다.
            if (extra != null) append(extra).append("\n\n")
            append(
                when {
                    Prefs(this@MainActivity).config() == null -> "설정을 모두 채우고 저장해 주세요."
                    !canWatch(this@MainActivity) -> "위치 권한을 '항상 허용'으로 켜야 집을 나서는 것을 감지합니다."
                    watching && Prefs(this@MainActivity).geofenceError.isNotEmpty() ->
                        "지오펜스 등록이 거절되었습니다(${Prefs(this@MainActivity).geofenceError}). " +
                            "위치와 'Google 위치 정확도'를 켜고 다시 열어 주세요."
                    watching -> "감시 중입니다. 평일 06:00~11:00에 집 반경을 벗어나면 하루 한 번 보냅니다."
                    else -> "지오펜스를 걸지 못했습니다."
                }
            )
        }
    }

    private fun save() {
        val deadlineMinutes = parseHhmm(deadline.text.toString())
        val radiusM = radius.text.toString().toIntOrNull()?.takeIf { it in 50..2000 }
        if (deadlineMinutes == null || radiusM == null) {
            status.text = "마감은 08:45 형식, 반경은 50~2000 사이 숫자로 넣어 주세요."
            return
        }
        Prefs(this).save(lat.text.toString(), lng.text.toString(), radiusM, deadlineMinutes, token.text.toString(), chatId.text.toString())
        val config = Prefs(this).config()
        if (config == null) {
            status.text = "위도·경도·토큰·채팅 ID를 모두 올바르게 넣어 주세요."
            return
        }
        if (askLocationIfNeeded()) return
        showStatus("확인 메시지를 보내는 중입니다…")
        Thread {
            val result = runBlocking {
                sendOverCellular(this@MainActivity, config.token, config.chatId, "출근 인증 연결 확인: 평일 아침 집을 나서면 이 채팅으로 보냅니다.")
            }
            runOnUiThread {
                showStatus(result.fold({ "모바일 데이터로 확인 메시지를 보냈습니다." }, { "보내지 못했습니다. ${it.message}" }))
            }
        }.start()
    }

    /**
     * 지금 집을 나선 것처럼 메시지를 백그라운드 작업으로 건다. 지오펜스 이탈과 같은 작업·재시도
     * 경로를 타므로, 아침을 기다리지 않고 끝까지 확인할 수 있다. 하루 한 번 표시는 건드리지 않는다.
     */
    private fun sendArrivalTest() {
        val config = Prefs(this).config()
        if (config == null) {
            status.text = "설정을 모두 채우고 저장해 주세요."
            return
        }
        val now = java.time.LocalDateTime.now()
        queueReport(this, "test-${System.currentTimeMillis()}", "[테스트] " + commuteText(now, config.deadlineMinutes))
        showStatus("출발 테스트를 걸었습니다. 모바일 데이터가 있으면 몇 초 안에 텔레그램에 [테스트] 메시지가 옵니다.")
    }

    /** 위치 권한이 모자라면 요청하고 true. 백그라운드 권한은 앞 권한을 받은 뒤 따로 요청해야 한다. */
    private fun askLocationIfNeeded(): Boolean {
        if (!hasPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 1)
            return true
        }
        if (!hasPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            // Android 11부터는 대화상자 대신 설정 화면이 열린다. 거기서 '항상 허용'을 고른다.
            requestPermissions(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION), 2)
            return true
        }
        return false
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val fine = hasPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        if (requestCode == 1 && fine) askLocationIfNeeded()
        showStatus(null)
        if (requestCode == 3 && fine) fillCurrentLocation()
    }

    @SuppressLint("MissingPermission")
    private fun fillCurrentLocation() {
        if (!hasPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 3)
            return
        }
        status.text = "현재 위치를 찾는 중입니다…"
        LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, null)
            .addOnSuccessListener { loc ->
                if (loc == null) {
                    status.text = "위치를 찾지 못했습니다. 위치를 켜고 다시 눌러 주세요."
                } else {
                    lat.setText("%.6f".format(loc.latitude))
                    lng.setText("%.6f".format(loc.longitude))
                    status.text = "채웠습니다(오차 약 ${loc.accuracy.toInt()}m). 저장을 눌러 주세요."
                }
            }
    }
}
