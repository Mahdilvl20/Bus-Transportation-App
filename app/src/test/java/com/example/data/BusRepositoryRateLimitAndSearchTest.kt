package com.example.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.api.TourismApi
import com.example.data.cache.StopDetailDao
import com.example.data.cache.StopDetailEntity
import com.example.data.repository.BusRepository
import com.example.model.AddressRequest
import com.example.model.AddressResponse
import com.example.model.ArrivalItem
import com.example.model.ArrivalRequest
import com.example.model.ArrivalsResponse
import com.example.model.NoticeResponse
import com.example.model.PanoramaResponse
import com.example.model.Stop
import com.example.util.PersianUtils
import kotlinx.coroutines.runBlocking
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BusRepositoryRateLimitAndSearchTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private class FakeDao : StopDetailDao {
        private val map = mutableMapOf<Long, StopDetailEntity>()
        override suspend fun getStopDetail(stopId: Long): StopDetailEntity? = map[stopId]
        override suspend fun getAllStopDetails(): List<StopDetailEntity> = map.values.toList()
        override suspend fun insert(entity: StopDetailEntity) {
            map[entity.stopId] = entity
        }
    }

    private class FakeApi(val onCall: () -> Unit = {}) : TourismApi {
        var arrivalsCalls = 0
        override suspend fun getAllArrivalsTime(request: ArrivalRequest): ArrivalsResponse {
            arrivalsCalls++
            onCall()
            return ArrivalsResponse(
                isSuccess = true,
                data = listOf(ArrivalItem(eta = "5 دقیقه", busCode = 101, destination = "آزادی", lineId = 2450))
            )
        }

        override suspend fun getAddress(request: AddressRequest): AddressResponse {
            onCall()
            return AddressResponse(isSuccess = false)
        }

        override suspend fun searchLocation(
            searchText: String,
            centerPoint: String,
            gid: Long,
            locationType: Int,
            subtype: Int
        ) = "[]".toResponseBody()

        override suspend fun getPanoramaImages(lng: Double, lat: Double): PanoramaResponse {
            onCall()
            return PanoramaResponse(success = false)
        }

        override suspend fun getNotice(): NoticeResponse {
            onCall()
            return NoticeResponse(isActive = false)
        }
    }

    @Test
    fun `enforces 20 second gap per stop while allowing immediate switch to a different stop`() = runBlocking {
        var virtualTimeMs = 1_000L
        val callTimestamps = mutableListOf<Long>()
        val fakeApi = FakeApi(onCall = { callTimestamps.add(virtualTimeMs) })

        val repo = BusRepository(
            context = context,
            api = fakeApi,
            stopDetailDaoOverride = FakeDao(),
            clockMs = { virtualTimeMs },
            sleeper = { waitMs -> virtualTimeMs += waitMs },
            minRequestIntervalMs = 20_000L
        )

        val stopA = Stop(id = 117312, name = "ایستگاه الف", lng = 51.66, lat = 32.64)
        val stopB = Stop(id = 117323, name = "ایستگاه ب", lng = 51.67, lat = 32.65)

        // First call for stopA at t = 1000ms -> immediate
        assertTrue(repo.getArrivals(stopA).isSuccess)
        assertEquals(1, fakeApi.arrivalsCalls)
        assertEquals(1_000L, callTimestamps.last())

        // Advance only 5s (t = 6000ms): calling same stopA hits fresh cache (0 network calls!)
        virtualTimeMs += 5_000L
        assertTrue(repo.getArrivals(stopA).isSuccess)
        assertEquals(1, fakeApi.arrivalsCalls)

        // Calling DIFFERENT stopB at t = 6000ms fires IMMEDIATELY (no 20s wait!)
        assertTrue(repo.getArrivals(stopB).isSuccess)
        assertEquals(2, fakeApi.arrivalsCalls)
        assertEquals(6_000L, callTimestamps.last())

        // Force-refreshing the SAME stopA at t = 6000ms must wait until t = 21,000ms
        assertTrue(repo.getArrivals(stopA, forceRefresh = true).isSuccess)
        assertEquals(3, fakeApi.arrivalsCalls)
        assertEquals(21_000L, callTimestamps.last())
    }

    @Test
    fun `sorts arrivals by earliest ETA and deduplicates same bus`() {
        val repo = BusRepository(
            context = context,
            api = FakeApi(),
            stopDetailDaoOverride = FakeDao()
        )
        val raw = listOf(
            ArrivalItem(eta = "شروع سرویس از 06:00", busCode = null, tripCode = 97, destination = "آبشار", lineId = 2645),
            ArrivalItem(eta = "12 دقیقه", busCode = 201, tripCode = 9, destination = "آزادی", lineId = 2450),
            ArrivalItem(eta = "3 دقیقه", busCode = 101, tripCode = 107, destination = "صفه", lineId = 2544),
            ArrivalItem(eta = "5 دقیقه", busCode = 101, tripCode = 107, destination = "صفه", lineId = 2544),
            ArrivalItem(eta = "0 دقیقه", busCode = 305, tripCode = 57, destination = "جمهوری", lineId = 2428)
        )
        val sorted = repo.normalizeAndSortArrivals(raw)
        assertEquals(4, sorted.size)
        assertEquals(57, sorted[0].tripCode)  // 0 min (arriving)
        assertEquals(107, sorted[1].tripCode) // 3 min (deduped over 5 min)
        assertEquals(9, sorted[2].tripCode)   // 12 min
        assertEquals(97, sorted[3].tripCode)  // out of service
    }

    @Test
    fun `searches bus lines by Persian or ASCII number and prefix`() = runBlocking {
        val repo = BusRepository(
            context = context,
            api = FakeApi(),
            stopDetailDaoOverride = FakeDao()
        )
        repo.loadStops()

        val line9 = repo.searchLines("خط ۹")
        assertTrue(line9.isNotEmpty())
        assertEquals("009", line9.first().lineNumber)
        assertEquals("9", line9.first().displayNumber)
        assertEquals(2450L, line9.first().outboundGid)
        assertEquals(2448L, line9.first().returnGid)

        val line79 = repo.searchLines("79")
        assertTrue(line79.any { it.displayNumber == "79" })
    }

    @Test
    fun `searches stops by Persian digits station code and name`() = runBlocking {
        val dao = FakeDao().apply {
            insert(
                StopDetailEntity(
                    stopId = 117323,
                    stationCode = "2229",
                    addressName = "شرکت میراب",
                    fullAddress = "اصفهان، شرکت میراب"
                )
            )
        }
        val repo = BusRepository(
            context = context,
            api = FakeApi(),
            stopDetailDaoOverride = dao
        )
        repo.loadStops()

        val byCode = repo.searchStops("کد ۲۲۲۹")
        assertTrue(byCode.isNotEmpty())
        assertEquals(117323L, byCode.first().id)

        val byFallbackCode = repo.searchStops("۷۳۱۲")
        assertTrue(byFallbackCode.any { it.id == 117312L })
    }

    @Test
    fun `parses numeric minutes for smart arrival alerts`() {
        assertEquals(0, PersianUtils.parseEtaMinutes("0 دقیقه"))
        assertEquals(2, PersianUtils.parseEtaMinutes("۲ دقیقه"))
        assertEquals(7, PersianUtils.parseEtaMinutes("7 دقیقه"))
        assertNull(PersianUtils.parseEtaMinutes("شروع سرویس از 06:00"))
        assertNull(PersianUtils.parseEtaMinutes(null))
    }

    @Test
    fun `arrivals failure records cooldown and exposes friendly server error`() = runBlocking {
        var virtualTimeMs = 1_000L
        val failingApi = object : TourismApi {
            override suspend fun getAllArrivalsTime(request: ArrivalRequest): ArrivalsResponse {
                throw retrofit2.HttpException(
                    retrofit2.Response.error<ArrivalsResponse>(500, "err".toResponseBody())
                )
            }
            override suspend fun getAddress(request: AddressRequest) = AddressResponse(isSuccess = false)
            override suspend fun searchLocation(
                searchText: String,
                centerPoint: String,
                gid: Long,
                locationType: Int,
                subtype: Int
            ) = "[]".toResponseBody()
            override suspend fun getPanoramaImages(lng: Double, lat: Double) = PanoramaResponse(success = false)
            override suspend fun getNotice() = NoticeResponse(isActive = false)
        }
        val repo = BusRepository(
            context = context,
            api = failingApi,
            stopDetailDaoOverride = FakeDao(),
            clockMs = { virtualTimeMs },
            sleeper = { waitMs -> virtualTimeMs += waitMs },
            minRequestIntervalMs = 20_000L
        )
        val stop = Stop(id = 117312, name = "ایستگاه الف", lng = 51.66, lat = 32.64)
        val res = repo.getArrivals(stop)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message?.contains("سرور") == true)
        assertEquals(20, repo.remainingCooldownSecondsForStop(stop.id))
    }
}
