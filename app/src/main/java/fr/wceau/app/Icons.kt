package fr.wceau.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

/** Pastilles de la carte : brun = toilettes, bleu = eau, anneau vert = ajoute par la communaute. */
object Icons {
    private val cache = HashMap<String, Drawable>()

    fun get(ctx: Context, kind: Kind, community: Boolean): Drawable {
        val key = kind.key + "-" + community
        return cache.getOrPut(key) { BitmapDrawable(ctx.resources, make(ctx, kind, community)) }
    }

    private fun make(ctx: Context, kind: Kind, community: Boolean): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val size = (40 * d).toInt()
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val r = size / 2f

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.color = if (kind == Kind.WATER) Color.parseColor("#1E88E5") else Color.parseColor("#6D4C41")
        c.drawCircle(r, r, r - 3 * d, fill)

        val ring = Paint(Paint.ANTI_ALIAS_FLAG)
        ring.style = Paint.Style.STROKE
        ring.strokeWidth = 3.5f * d
        ring.color = if (community) Color.parseColor("#43A047") else Color.WHITE
        c.drawCircle(r, r, r - 3 * d, ring)

        val tp = Paint(Paint.ANTI_ALIAS_FLAG)
        tp.textSize = 20 * d
        tp.textAlign = Paint.Align.CENTER
        val y = r - (tp.descent() + tp.ascent()) / 2f
        c.drawText(kind.emoji, r, y, tp)
        return bmp
    }
}
