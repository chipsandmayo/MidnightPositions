package com.chipsandmayo.midnightpositions.map

import com.chipsandmayo.midnightpositions.BuildConfig
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.CopyrightOverlay

/** Map tile source (OpenStreetMap by default, or a provider set in gradle.properties) plus its credit line. */
object MapTiles {
    private val custom: ITileSource? by lazy {
        val url = BuildConfig.MAP_TILE_URL
        if (url.isBlank()) null
        else object : OnlineTileSourceBase(
            "Custom", 0, 19, 256, "", arrayOf(url), BuildConfig.MAP_TILE_ATTRIBUTION
        ) {
            override fun getTileURLString(index: Long): String = url
                .replace("{z}", MapTileIndex.getZoom(index).toString())
                .replace("{x}", MapTileIndex.getX(index).toString())
                .replace("{y}", MapTileIndex.getY(index).toString())
        }
    }

    fun setup(map: MapView) {
        map.setTileSource(custom ?: TileSourceFactory.MAPNIK)
        // Required credit, shown bottom-right on every map
        val credit = CopyrightOverlay(map.context)
        credit.setAlignRight(true)
        credit.setTextSize(11)
        map.overlays.add(credit)
    }
}
