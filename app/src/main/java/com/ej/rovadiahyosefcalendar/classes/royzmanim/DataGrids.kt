package com.ej.rovadiahyosefcalendar.classes.royzmanim

import kotlin.math.abs
import kotlin.math.floor

/**
 * Where each kind of data changes from one place to the next: the grids of the sources themselves, as measured (30 December 2026; the
 * measurements are in CALCULATION-INVARIANTS.md). A place is in one cell of each, and its data are used until another cell is entered.
 */
internal object DataGrids {
    /** A cell of a grid, by its row and column. */
    data class Cell(val row: Int, val col: Int)

    private fun turn(col: Double, columns: Int) = Math.floorMod(col.toInt(), columns)

    // ── haze: CAMS global, every 0.4 degrees from the south pole and from 180 W ──
    private const val HAZE_DEG = 0.4

    /** The CAMS cell of a place. (Open-Meteo reports places to 0.1 degrees, but the values change only from one of these to the next.) */
    fun haze(lat: Double, lon: Double) =
        Cell(floor((lat + 90) / HAZE_DEG + 0.5).toInt(), turn(floor((lon + 180) / HAZE_DEG + 0.5), Math.round(360 / HAZE_DEG).toInt()))

    // ── the monthly averages: ECMWF's O1280 grid (about 9 km), whose rows hold fewer cells towards the poles ──
    private const val ROWS_TO_EQUATOR = 1280
    private const val ROW_DEG = 180 / (2 * ROWS_TO_EQUATOR + 0.5)
    /** Open-Meteo reports a cell's centre as a float: this close to a centre of the grid it is one. */
    private const val CENTRE_DEG = 1e-3

    private fun cellsInRow(row: Int) = 20 + 4 * minOf(row, 2 * ROWS_TO_EQUATOR - 1 - row)

    /** The cell of a place, rows from the north. */
    fun averages(lat: Double, lon: Double): Cell {
        val row = (ROWS_TO_EQUATOR - 1 - floor(lat / ROW_DEG).toInt()).coerceIn(0, 2 * ROWS_TO_EQUATOR - 1)
        val n = cellsInRow(row)
        return Cell(row, turn(floor(lon / (360.0 / n) + 0.5), n))
    }

    /** Whether a centre Open-Meteo reported is one of the grid's: when it isn't, the averages came from another grid, whose cells aren't known. */
    fun isAveragesCentre(lat: Double, lon: Double): Boolean {
        val c = averages(lat, lon)
        val step = 360.0 / cellsInRow(c.row)
        val dLat = (ROWS_TO_EQUATOR - 1 - c.row + 0.5) * ROW_DEG - lat
        val dLon = lon - Math.rint(lon / step) * step
        return abs(dLat) < CENTRE_DEG && abs(dLon) < CENTRE_DEG
    }

    // ── light pollution: the World Atlas (30 arc-seconds) as the refraction server reads it (zemaneh-shamayim light_pollution.py: TOP, LEFT, PX) ──
    private const val SKY_TOP = 85.0541668645001
    private const val SKY_LEFT = -180.00000000000003
    private const val SKY_PX = 0.008333330000000002

    fun sky(lat: Double, lon: Double) = Cell(floor((SKY_TOP - lat) / SKY_PX).toInt(), floor((lon - SKY_LEFT) / SKY_PX).toInt())

    // ── the forecast: no edges ──
    /**
     * How far from its own place a forecast is used, metres. Its air is blended along the path, so the times drift with the distance and
     * don't jump where one of the model's cells ends. Over this distance they moved by 0.1 to 0.2 s in the middle, and within 1.5 s 95 times in
     * 100 (44 places; over 1 km: 0.6 s and 4.4 s).
     */
    const val FORECAST_M = 250.0
}
