package com.example.util

import com.example.model.CitizenAuthoritiesData
import com.example.model.IcaEnvelope
import com.example.model.MunicipalNotificationItem
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import org.junit.Assert.assertEquals
import org.junit.Test

class MunicipalContentFilterTest {

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    @Test
    fun `filterActiveNotifications keeps active items and puts transit schedule notices first`() {
        val raw = listOf(
            MunicipalNotificationItem(id = 1, text = "متن قدیمی", displayStatus = false),
            MunicipalNotificationItem(id = 2, text = "تست", displayStatus = true),
            MunicipalNotificationItem(
                id = 3,
                text = "باشگاه امتیاز فعال شد",
                displayStatus = true
            ),
            MunicipalNotificationItem(
                id = 4,
                text = "نمایشگاه شهر آماده بازدید است",
                displayStatus = true
            ),
            MunicipalNotificationItem(
                id = 5,
                text = "ساعت فعالیت اتوبوسرانی در خطوط تندرو (BRT) از ۵:۵۰ است",
                displayStatus = true
            )
        )

        val active = MunicipalContentFilter.filterActiveNotifications(raw)
        assertEquals(2, active.size)
        assertEquals(5, active[0].id)
        assertEquals(4, active[1].id)
    }

    @Test
    fun `moshi parses authorities envelope accurately`() {
        val authJson = """
            {
              "data": {
                "authorities": {
                  "authorityState": "APPROVED",
                  "userType": "NORMAL_USER",
                  "mediaCount": 2,
                  "description": null,
                  "nationalCardImageApproved": true
                }
              },
              "message": "درخواست با موفقیت انجام شد",
              "messageCode": "0"
            }
        """.trimIndent()
        val authType = Types.newParameterizedType(IcaEnvelope::class.java, CitizenAuthoritiesData::class.java)
        val parsedAuth = moshi.adapter<IcaEnvelope<CitizenAuthoritiesData>>(authType).fromJson(authJson)
        assertEquals("APPROVED", parsedAuth?.data?.authorities?.authorityState)
        assertEquals(true, parsedAuth?.data?.authorities?.nationalCardImageApproved)
    }
}
