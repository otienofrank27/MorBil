package com.example

import com.example.data.LocalEventsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EventsCatalogTest {

    @Test
    fun `city hubs prioritize Nairobi and span Kenya and Africa`() {
        val hubNames = LocalEventsCatalog.cityHubs.map { it.name }
        assertEquals("Nairobi", hubNames.first())
        assertTrue(hubNames.containsAll(listOf("Nairobi", "Mombasa", "Kisumu", "Kampala", "Kigali", "Lagos", "Accra", "Cape Town")))
    }

    @Test
    fun `nearestCityHub resolves Kenyan and African coordinates accurately`() {
        assertEquals("Nairobi", LocalEventsCatalog.nearestCityHub(-1.265, 36.802).name)
        assertEquals("Mombasa", LocalEventsCatalog.nearestCityHub(-4.05, 39.67).name)
        assertEquals("Lagos", LocalEventsCatalog.nearestCityHub(6.45, 3.40).name)
    }
}
