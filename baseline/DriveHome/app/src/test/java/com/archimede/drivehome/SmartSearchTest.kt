package com.archimede.drivehome

import org.junit.Assert.assertEquals
import org.junit.Test

class SmartSearchTest {
    @Test fun normalizesAliasesAndPunctuation() {
        assertEquals("citta di roma",ItalianSearchIndex.normalize("Città di Roma"))
        assertEquals("sant agata",ItalianSearchIndex.normalize("Sant’Agata"))
        assertEquals("roma or milano",ItalianSearchIndex.normalize("Roma \"OR\" Milano"))
    }
    @Test fun retainsDistinctPlaceIdentityAndContext() {
        val capital=LocalPlace("Roma","IT",RoutePoint(41.9,12.5),1000000,"Lazio, IT","PPLC",1)
        val other=LocalPlace("Roma","IT",RoutePoint(43.0,11.0),100,"Other region, IT","PPL",2)
        assertEquals(2,listOf(capital,other).distinctBy{it.id}.size)
        assertEquals("Lazio, IT",capital.context)
    }
}
