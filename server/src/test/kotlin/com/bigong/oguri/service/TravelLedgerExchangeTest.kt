package com.bigong.oguri.service

import com.bigong.oguri.domain.TravelLedgerCurrency
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestTemplate
import java.time.Instant

class TravelLedgerExchangeTest {
    @Test
    fun `원본 외화 환율로 환산하고 마지막에 원 단위로 반올림한다`() {
        val client = RestTemplate()
        val provider = MockRestServiceServer.bindTo(client).build()
        provider.expect(requestTo("https://open.er-api.com/v6/latest/VND")).andRespond(
            withSuccess(
                """{"result":"success","time_last_update_unix":1700000000,"rates":{"KRW":0.055125}}""",
                MediaType.APPLICATION_JSON,
            ),
        )

        val rate = requireNotNull(ExchangeService(client).getLedgerRate(TravelLedgerCurrency.parse("VND")))
        assertEquals("0.055125", rate.krwPerMajorUnit.toPlainString())
        assertEquals(Instant.ofEpochSecond(1700000000), rate.asOf?.toInstant())
        assertEquals(13_230L, rate.convertToWon(240_000))
        assertEquals(6L, rate.convertToWon(100))
        provider.verify()
    }
}
