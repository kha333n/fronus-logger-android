package com.kha333n.fronus.data

import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The app must read both the pre-0.3 server and the v0.3 contract, and never fail on nulls or PHP's `[]`. */
class ModelsTest {
    @Test
    fun oldDeviceShapeParses() {
        val d = ApiJson.decodeFromString<Device>(
            """{"name":"fronus-inverter","model":"VM II","firmware":"0.1.0","settings":{"grid_mode":"auto"},
               "latest":{"ts":1797000000,"grid_v":231.0,"load_w":640,"soc":64,"mode":"B","grid_connected":true,"grid_w":100},
               "age_seconds":3,"online":true,"local":{"ip":"192.168.100.6","port":80},
               "active_alerts":[{"id":5,"code":"line_fail","severity":"info","title":"Grid lost","started_at":1797000000,"ended_at":null,"active":true}],
               "settings_pending":false,"inverter_loss_w":100,"today":null,"this_hour":null}""",
        )
        assertEquals(640.0, d.latest?.loadW)
        assertNull(d.todayTotals)
        assertNull(d.inverter)
        assertTrue(d.activeAlerts.single().active)
        assertFalse(d.activeAlerts.single().isAlert)
    }

    @Test
    fun newDeviceShapeParses() {
        val d = ApiJson.decodeFromString<Device>(
            """{"name":"fronus-inverter","latest":{"ts":1,"ac_charging":true,"scc_charging":null,"pv_a":4.2},
               "local":[],"inverter":{"output_priority":"sbu","bulk_v":56.4,"back_to_battery_v":0,"buzzer":null},
               "logger":{"fw":"0.4.0","rssi":-61,"free_heap":145000,"uptime_s":86400,"last_upload_at":null,
                        "link_ok_pct":83,"link_errors_10m":41,"skipped_1h":12,"kept_1h":348},
               "today_totals":{"pv_kwh":6.1,"load_kwh":6.9,"house_sun_kwh":3.1,"house_batt_kwh":1.4,"house_grid_kwh":2.4,
                               "self_powered_pct":null,"saved":243,"wasted":184,"savings":243,"currency":"PKR","price_now":54}}""",
        )
        assertNull(d.local)
        assertEquals(true, d.latest?.acCharging)
        assertEquals("56.4", canonical(d.inverter?.get("bulk_v")))
        assertEquals("0", canonical(d.inverter?.get("back_to_battery_v")))
        assertEquals("", canonical(d.inverter?.get("buzzer")))
        assertEquals(-61, d.logger?.rssi)
        assertEquals(83, d.logger?.linkOkPct)
        assertEquals(12, d.logger?.skipped1h)
        assertEquals(348, d.logger?.kept1h)
        val t = d.todayTotals!!
        assertEquals(65.2, t.selfPowered!!, 0.1)   // computed from the split when the server sends null
        assertEquals(184.0, t.wasted)
    }

    @Test
    fun emptyPhpArraysBecomeNull() {
        val d = ApiJson.decodeFromString<Device>("""{"name":"x","inverter":[],"logger":[],"today_totals":[]}""")
        assertNull(d.inverter)
        assertNull(d.logger)
        assertNull(d.todayTotals)
        val s = ApiJson.decodeFromString<SettingsResponse>("""{"desired":[],"reported":{"grid_mode":"on"},"options":[]}""")
        assertEquals("on", canonical(s.value("grid_mode")))
        assertTrue(s.settingOptions().isEmpty())
    }

    @Test
    fun settingsOptionsKeepServerOrderAndLabels() {
        val s = ApiJson.decodeFromString<SettingsResponse>(
            """{"desired":{"max_charge_a":null},"reported":{"max_charge_a":120,"buzzer":"off","back_to_battery_v":0.0},
               "pending":false,"tariff_per_kwh":54.0,"grid_lost_alert_soc":null,
               "tariff_history":[{"rate_per_kwh":54,"currency":"PKR","effective_from":"2026-10-01"},
                                 {"rate_per_kwh":50,"currency":"PKR","effective_from":1790000000}],
               "options":{
                 "output_priority":{"label":"Power the house from","group":"Priorities","type":"choice","values":["sbu","solar_first","utility_first"],
                                    "labels":{"sbu":"Solar, battery, then grid"}},
                 "max_charge_a":{"label":"Max charging current","group":"Charging","type":"number","unit":"A","values":[10,20,30]},
                 "back_to_battery_v":{"label":"Back to battery at","group":"Battery","type":"number","unit":"V","values":[0,48.0,49.0],
                                      "labels":{"0":"Battery full"}},
                 "buzzer":{"label":"Buzzer","group":"Inverter","type":"choice","values":["on","off"],"labels":{"on":"On","off":"Off"}},
                 "broken":"not an object"}}""",
        )
        val o = s.settingOptions()
        assertEquals(listOf("output_priority", "max_charge_a", "back_to_battery_v", "buzzer"), o.map { it.key })
        assertEquals(listOf("Priorities", "Charging", "Battery", "Inverter"), o.map { it.group }.distinct())
        assertEquals("120", canonical(s.value("max_charge_a")))      // desired null falls back to reported
        assertEquals("0", canonical(s.value("back_to_battery_v")))
        assertEquals("Battery full", o[2].labels[canonical(s.value("back_to_battery_v"))])
        assertTrue(o[3].isOnOff)
        assertEquals("48", canonical(o[2].values[1]))
        assertEquals(JsonPrimitive(48.0), o[2].values[1])
        assertEquals(30, s.gridLostAlertSoc ?: 30)
        assertEquals(2, s.tariffHistory.size)
    }

    @Test
    fun alertDetailsAcceptTextObjectOrNull() {
        val a = ApiJson.decodeFromString<AlertsResponse>(
            """{"alerts":[
                 {"code":"grid_lost_low_battery","severity":"warning","title":"Grid lost with low battery","started_at":1,"details":"Battery at 23%"},
                 {"code":"over_load","severity":"fault","title":"Overload","started_at":2,"ended_at":3,"details":{"text":"Load above 100%"}},
                 {"code":"line_fail","severity":"info","title":"Grid lost","started_at":4,"details":null}]}""",
        ).alerts
        assertEquals("Battery at 23%", a[0].detailText)
        assertEquals("Load above 100%", a[1].detailText)
        assertNull(a[2].detailText)
        assertEquals(listOf(true, true, false), a.map { it.isAlert })
        assertEquals("over_load@2", a[1].key)
    }
}
