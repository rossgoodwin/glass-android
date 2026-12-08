package com.rossgoodwin.glass.sky

import android.graphics.Bitmap
import android.graphics.Canvas
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.time.Instant

/*
 * The picture check. Draws the glass for the flights in the answer file (Fixtures), which the page wrote as it drew
 * its own glass, at the same screen and clock, with Android's own graphics (Robolectric's native mode), and saves each
 * picture under build/glass-pictures for the eye.
 *
 * It fails on what the glass must always get right: the night ground in every corner, and every body standing where
 * the page put it, within a unit of the glass, and on the page's side of the sphere.
 *
 * It also checks the zodiac against where the page put it (zodiacMatches), on the picture's flight and on the others
 * the page flew for the other readings and the traditional chart (readings).
 *
 * Also: a body's name swapped in for its glyph moves nothing on the glass; the calibration test (Cal) answers the
 * four cases the page's calGyro answers (worked out by running the page's own code in node); and the whole screen a
 * moment after a touch with a name up, the calibration square showing and Recenter's buttons along the top, for the
 * eye.
 *
 * The instruments round the sphere, fed the readings the page took (readingsOf), are checked against where and how
 * the page drew each (instrumentsMatch): its place round the ring, needle, arc, small sphere's ring, wind arrow and
 * the small ball's lean under it, sea line and dot, figure and name, and its age (holes, mask, dimming). The last of
 * the other flights runs two and a half hours with sources stopping, so fresh, dotted and gone all show, and the ring
 * respaced for what is left.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
open class GlassPictureTest {
    /** The answer file this class replays; SkyTwinTest replays the iOS twins' copy. */
    protected open val fixture: File get() = Fixtures.SAMPLE
    protected open val tag: String get() = "glass"

    private fun mono() {   // DM Mono, as the app loads it from its assets
        val f = File("src/main/assets/" + Picture.MONO_ASSET)
        assertTrue("DM Mono is bundled at ${f.path}", f.exists())
        Picture.mono = android.graphics.Typeface.createFromFile(f)
        val g = File("src/main/assets/" + Picture.COND_ASSET)   // and the clock's Sofia Sans Extra Condensed at 250
        assertTrue("Sofia is bundled at ${g.path}", g.exists())
        Picture.cond = android.graphics.Typeface.createFromFile(g)
        val v = File("src/main/assets/" + Picture.COND300_ASSET)   // and the instruments' figures, at 300
        assertTrue("Sofia at 300 is bundled at ${v.path}", v.exists())
        Picture.cond300 = android.graphics.Typeface.createFromFile(v)
    }

    /**
     * The rune engine's port (RuneEngine, RuneSelf) against the answers the page's own engine gave when run in
     * node: the base rune for each seed, self over a few lists and seeds, and gather over whole
     * records (Figure's raw strokes and all).
     */
    @Test
    fun runes() {
        val R = JSONObject(fixture.readText()).getJSONObject("runes")
        val base = R.getJSONArray("base")
        for (i in 0 until base.length()) { val e = base.getJSONArray(i); assertEquals("the base rune for seed ${e.getLong(0)}", e.getString(1), RuneEngine.encode(RuneSelf.base(e.getLong(0)))) }
        val self = R.getJSONArray("self")
        for (i in 0 until self.length()) {
            val e = self.getJSONObject(i); val l = e.getJSONArray("list")
            val list = (0 until l.length()).map { val q = l.getJSONArray(it); RuneSelf.Entry(RuneEngine.decode(q.getString(0))!!, q.getInt(1), "test") }
            assertEquals("self over $l, seed ${e.getLong("seed")}", e.getString("code"), RuneEngine.encode(RuneSelf.self(list, e.getLong("seed"))))
        }
        val gat = R.getJSONArray("gather")
        for (i in 0 until gat.length()) {
            val e = gat.getJSONObject(i); val rec = e.getJSONObject("records"); val got = e.getJSONArray("got")
            val mine = RuneSelf.gather { k -> rec.optJSONObject(k) }
            assertEquals("gather over ${rec.keys().asSequence().toList()}: how many", got.length(), mine.size)
            for (n in 0 until got.length()) { assertEquals("gather: rune $n", got.getJSONArray(n).getString(0), RuneEngine.encode(mine[n].g)); assertEquals("gather: rune $n's weight", got.getJSONArray(n).getInt(1), mine[n].w) }
        }
        println("runes: ${base.length()} base runes, ${self.length()} consensus runes and ${gat.length()} gatherings match the page's engine")
    }

    /** The readings the page held for a flight (its export, the sea's hours, when each source last answered), as the
     *  app's sources fill them. */
    internal fun readingsOf(fx: JSONObject): Readings {
        val r = Readings(); val j = fx.getJSONObject("readings")
        fun d(o: JSONObject, k: String): Double? = if (o.has(k) && !o.isNull(k)) o.getDouble(k) else null
        r.units = j.optString("units", "c").ifEmpty { "c" }
        j.optJSONObject("wx")?.let { w -> r.wx = Readings.Wx(d(w, "baro_hpa"), if (w.isNull("baro_trend")) null else w.optString("baro_trend"), d(w, "wind_dir"), d(w, "wind_kt"), d(w, "temp_c"), d(w, "cloud")) }
        r.kp = d(j, "kp"); r.tone = d(j, "tone"); r.hush = d(j, "hush")
        j.optJSONObject("sea")?.let { s -> val a = s.getJSONArray("sl"); r.sea = Readings.Sea((0 until a.length()).map { if (a.isNull(it)) null else a.getDouble(it) }, s.getInt("i"), s.getString("state")) }
        val got = j.optJSONObject("got"); if (got != null) for (k in got.keys()) r.got[k] = got.getLong(k)
        return r
    }

    /**
     * Each instrument where and as the page drew it (the "instruments" it wrote down, every figure the page's
     * target, never mid-fade): which are on the glass and in what order, each one's place, whether it has a reading,
     * its needle, arc, wind arrow (and the small ball's lean it lies on), small sphere's ring, sea line and dot, its figure
     * and name, and its age: how far into its dots, the mask, the holes' size. Called after a draw.
     */
    private fun instrumentsMatch(what: String, fx: JSONObject, scene: Scene) {
        val pg = fx.getJSONArray("instruments"); val I = scene.instruments.live
        assertEquals("$what: the instruments on the glass", (0 until pg.length()).map { pg.getJSONObject(it).getString("id") }, I.map { it.g.id })
        for (n in 0 until pg.length()) {
            val p = pg.getJSONObject(n); val s = I[n]; val id = s.g.id
            near("$what: $id's place", s.x, s.y, p.getDouble("x"), p.getDouble("y"), 0.08)
            assertEquals("$what: $id has a reading", p.getBoolean("live"), s.live)
            assertEquals("$what: $id's figure", p.getString("val"), s.text)
            assertEquals("$what: $id's name", p.getString("lab"), s.lab)
            assertEquals("$what: $id's age", p.getDouble("age"), s.k, 0.015)
            assertEquals("$what: $id's mask", p.getBoolean("mask"), s.mask)
            assertEquals("$what: $id's holes", p.getDouble("r"), s.dotR.to, 0.03)
            if (p.has("needle") && !p.isNull("needle")) assertEquals("$what: $id's needle", p.getDouble("needle"), s.v.to, 0.06)
            if (p.has("arc") && !p.isNull("arc")) assertEquals("$what: $id's arc", p.getDouble("arc"), 100 - s.v.to * 100, 0.06)
            if (p.has("wind") && !p.isNull("wind")) {
                assertEquals("$what: the wind's arrow", p.getDouble("wind"), s.v.to, 0.06)
                val M = scene.glass.mat(true); val wt = p.getJSONArray("wt")
                for ((k, m) in listOf(M.a, M.b, M.c, M.d).withIndex()) assertEquals("$what: the small ball's lean under the wind ($k)", wt.getDouble(k), m, 1e-4)
            }
            if (p.has("cap") && !p.isNull("cap")) {
                val q = p.getJSONArray("cap"); val mine = s.ring!!
                assertEquals("$what: $id's ring", q.length(), mine.size)
                for (k in 0 until q.length()) near("$what: $id's ring point $k", mine[k][0], mine[k][1], q.getJSONArray(k).getDouble(0), q.getJSONArray(k).getDouble(1), 0.08)   // the page writes each axis to a tenth
            }
            if (p.has("wave") && !p.isNull("wave")) {
                val q = p.getJSONArray("wave"); val mine = s.wave!!
                assertEquals("$what: the sea's hours", q.length(), mine.size)
                for (k in 0 until q.length()) near("$what: the sea's point $k", mine[k][0], mine[k][1], q.getJSONArray(k).getDouble(0), q.getJSONArray(k).getDouble(1), 0.006)
                val dt = p.getJSONArray("dot"); near("$what: the sea's dot", s.dx.to, s.dy.to, dt.getDouble(0), dt.getDouble(1), 0.06)
            }
            println("instruments: $what $id at ${"%.1f".format(s.x)} ${"%.1f".format(s.y)} '${s.text}' '${s.lab}' age ${"%.3f".format(s.k)}${if (s.mask) " dotted" else ""} matches the page")
        }
        val gone = Instruments.GAUGES.map { it.id }.filter { id -> I.none { it.g.id == id } }
        println("instruments: $what: ${I.size} on the glass${if (gone.isEmpty()) "" else ", gone: $gone"}")
    }

    /** The you-rune's and the clock's records for a flight (youRead's), fed to the scene. */
    private fun feed(fx: JSONObject, scene: Scene, t: Long) {
        val rec = fx.optJSONObject("records") ?: JSONObject()
        val get = { k: String -> if (rec.has(k)) JSONObject(rec.getString(k)) else null }
        val seed = get(You.SEED)!!.getLong("seed") and 0xffffffffL
        scene.records(get, seed, if (fx.has("takeoff")) fx.getLong("takeoff") else null, fx.optString("tz", ""), t)
        if (fx.has("readings")) scene.readings(readingsOf(fx), t - 2000)   // a moment before, so a name's first crossing (Sea to Sea rising) is over
    }

    /**
     * The rune at the middle where the page drew it (youDraw's pieces, near and far, each within a hundredth or so of a
     * unit), its clearing, its stroke's width and ends; the clock's and the time aloft's figures and places, the hour
     * ring's sweep and strength, and the clock's boxes the signs give way to (zrPlace's z.box). Called after a draw.
     */
    private fun youMatches(what: String, fx: JSONObject, scene: Scene, phone: Boolean) {
        val yp = fx.getJSONObject("you"); val Y = scene.you; val L = Y.you!!
        assertEquals("$what: the clearing under the rune", yp.getDouble("r"), Y.r, 0.06)
        assertEquals("$what: the rune's stroke", yp.getDouble("width"), L.sw, 0.006)
        val cap = mapOf("round" to "round", "angled" to "butt", "square" to "square").getValue(L.ends)
        assertEquals("$what: the rune's ends", yp.getString("cap"), cap)
        for ((side, mine) in listOf("near" to L.near, "far" to L.far)) {
            val pg = yp.getJSONArray(side)
            assertEquals("$what: the rune's $side pieces", pg.length(), mine.size)
            for (i in 0 until pg.length()) for (k in 0 until 4) assertEquals("$what: the rune's $side piece $i", pg.getJSONArray(i).getDouble(k), mine[i][k].toDouble(), 0.02)
        }
        val cp = fx.getJSONObject("clock"); val C = scene.clock
        assertEquals("$what: the clock", cp.getString("text"), C.figures()[0]); assertEquals("$what: the time aloft", cp.getString("aloft"), C.figures()[1])
        assertEquals("$what: the clock's place", cp.getDouble("y"), C.y, 0.06); assertEquals("$what: the time aloft's place", cp.getDouble("ey"), C.ey, 0.06)
        val hr = cp.getJSONObject("hour")
        assertEquals("$what: the hour ring's sweep", 360 - hr.getDouble("offset"), C.deg, 0.2)
        val zp = fx.optJSONObject("zodiac"); val pb = zp?.optJSONArray("box")
        val mine = C.boxes(phone)
        if (pb != null) {
            assertEquals("$what: the clock's boxes", pb.length(), mine.size)
            for (i in 0 until pb.length()) {
                val b = pb.getJSONArray(i)
                println("clock: $what box $i here ${mine[i].joinToString { "%.1f".format(it) }}; page ${(0 until 4).joinToString { "%.1f".format(b.getDouble(it)) }}")
                for (k in 0 until 4) assertEquals("$what: the clock's box $i", b.getDouble(k), mine[i][k], 2.0)
            }
        }
        println("you: $what: ${L.near.size} near and ${L.far.size} far pieces, clearing ${"%.1f".format(Y.r)}, ${L.ends}; clock ${C.figures()} match the page")
    }

    @Test
    fun calibration() {
        // The page's calGyro, run in node on the same readings, answered: a gyroscope that agrees keeps the
        // square down; one that sees a quarter of the turn brings it up after one stretch (22.5 degrees); one that turns
        // the other way is judged untrustworthy and says nothing; one that sees two thirds misses twice (10.5 degrees).
        fun run(compass: Double, gyro: Double, secs: Int): Cal {
            val c = Cal()
            for (k in 0..secs * 20) { val t = k * 50L; c.pose((100 + compass * t / 1000) % 360, 0.0, 0.0, t); c.gyro(doubleArrayOf(gyro, 0.0, 0.0), t, t) }
            return c
        }
        val good = run(2.0, 2.0, 100); assertFalse("a gyroscope that agrees keeps the square down", good.on); assertFalse(good.dead)
        val drag = run(2.0, 0.5, 20); assertTrue("a compass dragged 22 degrees brings the square up", drag.on); assertEquals(22.5, drag.last, 0.01)
        val neg = run(2.0, -2.0, 20); assertFalse("a gyroscope turning the wrong way says nothing", neg.on); assertEquals(60.0, neg.last, 0.01)
        val miss = run(2.0, 1.3, 40); assertTrue("two misses bring the square up", miss.on); assertEquals(10.5, miss.last, 0.01)
        // The square's showing: up over eight seconds, at rest after three minutes, then only with the labels.
        val c = Cal(); c.set(true, 0L)
        assertEquals(0f, c.alpha(0L, false), 0.001f); assertEquals(1f, c.alpha(8000L, false), 0.001f)
        assertEquals(Cal.REST_MS, c.nextAt())
        c.alpha(Cal.REST_MS, false); assertEquals(0f, c.alpha(Cal.REST_MS + 8000, false), 0.001f)
        c.alpha(Cal.REST_MS + 9000, true); assertEquals(1f, c.alpha(Cal.REST_MS + 9800, true), 0.001f)
    }

    /** A scene for a flight in the answer file: its place, its chart's settings, and the page held at the slider's angle, settled. */
    private fun scene(fx: JSONObject): Scene {
        val st = fx.getJSONObject("state"); val loc = st.optJSONObject("loc")
        val scene = Scene(loc?.getDouble("lat"), loc?.getDouble("lon"))
        val set = fx.optJSONObject("settings") ?: JSONObject(); val b = st.optJSONObject("birth")
        scene.chart(b != null && b.optString("date", "").isNotEmpty(), set.optString("zodiac"), set.optString("wheel"), set.optString("houses"))
        scene.glass.tilt(fx.optDouble("tilt", 90.0))
        scene.glass.settle()
        return scene
    }

    private fun near(what: String, nx: Double, ny: Double, px: Double, py: Double, tol: Double = 1.0) {
        val d = Math.hypot(nx - px, ny - py)
        assertTrue("$what stands ${"%.2f".format(d)} units from the page's place (here ${"%.1f".format(nx)} ${"%.1f".format(ny)}, page $px $py)", d < tol)
    }

    /**
     * The zodiac where the page put it (the "zodiac" it wrote down): the sphere's radius, the hoop's points or
     * the ring, each sign's stroke, each sign's glyph (where, which, shown, faint or hidden, near or far), each house's
     * stroke and number, and the ring's marks. Called after the scene has drawn once.
     */
    private fun zodiacMatches(what: String, fx: JSONObject, scene: Scene) {
        val zp = fx.optJSONObject("zodiac")
        val Z = scene.zodiac
        if (zp == null) { assertFalse("$what: no chart, no zodiac", Z.hoop || Z.flat); return }
        assertEquals("$what: the sphere's radius", zp.getDouble("DR"), scene.DR, 0.01)
        val hoop = zp.getJSONArray("hoop")
        assertEquals("$what: by true bearings, a hoop; on the chart, a ring", hoop.length() > 0, Z.hoop)
        for (i in 0 until hoop.length()) {
            val pts = hoop.getJSONObject(i).getJSONArray("pts"); val mine = Z.hoopPts[i]
            assertEquals("$what: the hoop's points", pts.length(), mine.size)
            for (n in 0 until pts.length()) near("$what: the hoop's point $i.$n", mine[n][0], mine[n][1], pts.getJSONArray(n).getDouble(0), pts.getJSONArray(n).getDouble(1))
            assertEquals("$what: the hoop's half $i, faint under the ground or not", hoop.getJSONObject(i).getDouble("op"), if (i == Z.hoopLow) Zodiac.Z_LOW.toDouble() else 1.0, 0.001)
        }
        if (!zp.isNull("ring")) assertEquals("$what: the ring", zp.getDouble("ring"), Z.ringR, 0.01)
        val signs = zp.getJSONArray("signs"); val ticks = zp.getJSONArray("ticks")
        assertEquals("$what: one sign to a segment", signs.length(), Z.signs.size)
        var shown = 0
        for (i in 0 until signs.length()) {
            val p = signs.getJSONObject(i); val s = Z.signs[i]; val t = ticks.getJSONObject(i).getJSONArray("pts"); val k = Z.ticks[i]
            near("$what: the stroke before ${s.name}", k[0], k[1], t.getJSONArray(0).getDouble(0), t.getJSONArray(0).getDouble(1))
            near("$what: the stroke before ${s.name} (its far end)", k[2], k[3], t.getJSONArray(1).getDouble(0), t.getJSONArray(1).getDouble(1))
            assertEquals("$what: segment $i's glyph", p.getInt("g"), s.k)
            val base = if (s.k == Zodiac.OPH) 0.0 else s.base   // the page sets a letter by its baseline and Ophiuchus by its middle
            println("zodiac: $what ${s.name} here ${"%.1f".format(s.x)} ${"%.1f".format(s.y + base)} op ${s.op} far ${s.far}; page ${p.getDouble("x")} ${p.getDouble("y")} op ${p.getDouble("op")} far ${p.getBoolean("far")}")
            assertEquals("$what: ${s.name} drawn, faint or hidden as the page has it", p.getDouble("op"), s.op.toDouble(), 0.001)
            if (s.op > 0f) { shown++; near("$what: ${s.name}'s glyph", s.x, s.y + base, p.getDouble("x"), p.getDouble("y")); assertEquals("$what: ${s.name} on the page's side", p.getBoolean("far"), s.far) }
        }
        val hs = zp.getJSONArray("houses")
        assertEquals("$what: the houses", hs.length(), Z.houses.size)
        for (i in 0 until hs.length()) {
            val p = hs.getJSONObject(i); val h = Z.houses[i]; val t = p.getJSONArray("pts")
            near("$what: house ${h.n}'s stroke", h.x0, h.y0, t.getJSONArray(0).getDouble(0), t.getJSONArray(0).getDouble(1))
            near("$what: house ${h.n}'s stroke (its far end)", h.x1, h.y1, t.getJSONArray(1).getDouble(0), t.getJSONArray(1).getDouble(1))
            val y = h.y + Z.f * 0.78 * 0.35
            println("zodiac: $what house ${h.n} here ${"%.1f".format(h.x)} ${"%.1f".format(y)} op ${h.op}; page ${p.getDouble("x")} ${p.getDouble("y")} op ${p.getDouble("nop")}")
            assertEquals("$what: house ${h.n}'s number drawn, faint or hidden as the page has it", p.getDouble("nop"), h.op.toDouble(), 0.001)
            near("$what: house ${h.n}'s number", h.x, y, p.getDouble("x"), p.getDouble("y"))
            if (h.op > 0f) assertEquals("$what: house ${h.n}'s number on the page's side", p.getBoolean("far"), h.far)
        }
        val mk = zp.getJSONArray("marks")
        assertEquals("$what: the ring's marks", mk.length(), if (Z.flat) Z.ringAt.size else 0)
        for (i in 0 until mk.length()) { val p = mk.getJSONObject(i); val q = Z.ringAt[p.getInt("j")]; near("$what: ${Sky.PL[p.getInt("j")].first}'s mark on the ring", q[0], q[1], p.getDouble("x"), p.getDouble("y")) }
        println("zodiac: $what: ${Z.signs.size} signs ($shown drawn), ${Z.houses.size} houses, DR ${scene.DR} match the page")
    }

    /**
     * The other flights in the answer file (sidereal, the constellations, the traditional chart, with Placidus
     * houses): the bodies and the zodiac where the page put them, and each drawn with its glyphs up, for the eye.
     */
    @Test
    fun readings() {
        mono()
        val all = JSONObject(fixture.readText())
        val s = all.getJSONObject("screen"); val dpr = s.getDouble("dpr")
        val w = Math.round(s.getInt("width") * dpr).toInt(); val h = Math.round(s.getInt("height") * dpr).toInt()
        val fl = all.optJSONArray("flights")
        assertTrue("the sample flight carries the other readings", fl != null && fl.length() > 0)
        for (n in 0 until fl!!.length()) {
            val fx = fl.getJSONObject(n); fx.put("screen", s); if (!fx.has("tilt")) fx.put("tilt", all.optDouble("tilt", 90.0))
            val what = fx.getJSONObject("state").getJSONObject("loc").getString("name") + " " + fx.getJSONObject("settings")
            val scene = scene(fx); val t = Instant.parse(fx.getString("time")).toEpochMilli()
            feed(fx, scene, t)
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, scene))
            scene.zodiac.settle()   // the page's picture waits for the ring's marks to come in; the native one is drawn settled too
            zodiacMatches(what, fx, scene)
            youMatches(what, fx, scene, Picture.phone(w, h, dpr.toFloat()))
            instrumentsMatch(what, fx, scene)
            val bodies = fx.getJSONArray("bodies")
            for (i in 0 until bodies.length()) {
                val b = bodies.getJSONObject(i); val m = scene.labels.marks[b.getInt("j")]
                near("$what: ${b.getString("name")}", m.X, m.Y, b.getDouble("x"), b.getDouble("y"))
                assertEquals("$what: ${b.getString("name")} on the page's side", b.getBoolean("far"), m.far)
            }
            scene.touched(t - 1000)
            Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, scene))
            FileOutputStream(Fixtures.picture("$tag-${n + 1}.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

            // A touch on each sign's glyph shows its name there, and a touch on each ring mark its body's, and nothing
            // on the glass moves.
            val ppu = minOf(w, h) / 1000.0 / dpr
            fun where() = scene.labels.marks.map { doubleArrayOf(it.X, it.Y, it.ox, it.oy, it.slot.toDouble()) } + scene.zodiac.signs.map { doubleArrayOf(it.x, it.y) }
            val before = where()
            for (sg in scene.zodiac.signs.toList()) {
                if (sg.op == 0f || sg.k < 0) continue
                assertTrue("$what: a touch on ${sg.name}'s glyph finds it", scene.bodyName(sg.x, sg.y, ppu, t))
                assertEquals("$what: the touch names ${sg.name}", Scene.SIGN + sg.i, scene.named)
                Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, scene))
                val now = where(); for (i in before.indices) assertTrue("$what: something moved when ${sg.name}'s name came up", before[i].contentEquals(now[i]))
            }
            for (m in scene.labels.marks.filter { it.on && !it.lead && it.word == null }) {   // the ring's marks; the galaxy's two names are words already and take no body's name
                assertTrue("$what: a touch on ${Sky.PL[m.j].first}'s mark on the ring finds it", scene.bodyName(m.X, m.Y, ppu, t))
                assertEquals("$what: the touch names ${Sky.PL[m.j].first} on the ring", m.id, scene.named)
            }
            if (fx.getJSONObject("settings").optString("wheel") == "trad" && n == 2) {   // for the eye: a sign's name up on the chart
                val sg = scene.zodiac.signs.first { it.op > 0f }; scene.bodyName(sg.x, sg.y, ppu, t)
                Picture.draw(Canvas(bmp), w, h, Picture.Frame(t, dpr.toFloat(), null, scene))
                FileOutputStream(Fixtures.picture("$tag-named.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    @Test
    fun sampleFlight() {
        mono()
        val fx = JSONObject(fixture.readText())
        val s = fx.getJSONObject("screen")
        val dpr = s.getDouble("dpr")
        val w = Math.round(s.getInt("width") * dpr).toInt()
        val h = Math.round(s.getInt("height") * dpr).toInt()
        val scene = scene(fx)
        feed(fx, scene, Instant.parse(fx.getString("time")).toEpochMilli())
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Picture.draw(Canvas(bmp), w, h, Picture.Frame(Instant.parse(fx.getString("time")).toEpochMilli(), dpr.toFloat(), null, scene))
        FileOutputStream(Fixtures.picture("$tag.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        zodiacMatches("the picture's flight", fx, scene)
        youMatches("the picture's flight", fx, scene, Picture.phone(w, h, dpr.toFloat()))
        instrumentsMatch("the picture's flight", fx, scene)

        // The glass is always dark: the corners hold the night ground, as the page's do.
        for ((x, y) in listOf(2 to 2, w - 3 to 2, 2 to h - 3, w - 3 to h - 3)) assertEquals("ground at $x,$y", Picture.GROUND, bmp.getPixel(x, y))

        // Every body where the page put it, and on the same side of the sphere.
        val bodies = fx.optJSONArray("bodies")
        assertTrue("the page's bodies are in the sample flight", bodies != null && bodies.length() == Sky.PL.size)
        for (i in 0 until bodies!!.length()) {
            val b = bodies.getJSONObject(i); val m = scene.labels.marks[b.getInt("j")]
            val d = Math.hypot(m.X - b.getDouble("x"), m.Y - b.getDouble("y"))
            println("glass: ${b.getString("name")} here ${"%.2f".format(m.X)} ${"%.2f".format(m.Y)} page ${b.getDouble("x")} ${b.getDouble("y")} off ${"%.3f".format(d)}")
            assertTrue("${b.getString("name")} stands ${"%.2f".format(d)} units from the page's place", d < 1.0)
            assertEquals("${b.getString("name")} on the page's side", b.getBoolean("far"), m.far)
        }

        // No place yet: the glass and its lines still draw, as the page's do.
        val bare = Scene(null, null); bare.glass.tilt(90.0); bare.glass.settle()
        val bb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Picture.draw(Canvas(bb), w, h, Picture.Frame(Instant.parse(fx.getString("time")).toEpochMilli(), dpr.toFloat(), null, bare))
        val s0 = minOf(w, h) / 1000.0; val cx = (w / 2.0).toInt(); val oy = (h - 1000 * s0) / 2
        val rimHit = ((oy + 210 * s0).toInt()..(oy + 240 * s0).toInt()).any { bb.getPixel(cx, it) != Picture.GROUND }
        assertTrue("with no place, the sphere's rim still draws", rimHit)

        // The same flight a second after a touch, with the glyphs up (for the eye; the page's
        // picture has them faded). No two glyphs may sit on each other.
        val t = Instant.parse(fx.getString("time")).toEpochMilli()
        scene.touched(t - 1000)
        val lb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Picture.draw(Canvas(lb), w, h, Picture.Frame(t, dpr.toFloat(), null, scene))
        FileOutputStream(Fixtures.picture("$tag-labels.png")).use { lb.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val on = scene.labels.marks.filter { it.on && it.word == null }
        assertEquals("the galaxy's three names, the nearest galaxies', the swarm's label, the supergalactic circle's, the heading's and the solar apex's stand on the glass", 3 + Labels.NG_N + 4, scene.labels.marks.count { it.on && it.word != null })   // Galactic center, Milky Way, Galactic plane, the five galaxies and Dwarf galaxies (Galaxy.kt), placed with the glyphs
        for (a in on) for (b in on) if (a.id < b.id) {
            val ax = a.X + a.ox; val ay = a.Y + a.oy; val bx = b.X + b.ox; val by = b.Y + b.oy
            val ow = minOf(ax + a.w / 2, bx + b.w / 2) - maxOf(ax - a.w / 2, bx - b.w / 2); val oh = minOf(ay + a.f * 0.15, by + b.f * 0.15) - maxOf(ay - a.f * 0.8, by - b.f * 0.8)
            assertTrue("${Sky.PL[a.j].first} and ${Sky.PL[b.j].first} glyphs overlap", ow <= 0 || oh <= 0 || ow * oh < 0.15 * a.w * a.f)
        }

        // A finger on each body's glyph in turn puts that body's name there, and nothing on the glass moves.
        val ppu = minOf(w, h) / 1000.0 / dpr
        fun where() = scene.labels.marks.map { doubleArrayOf(it.X, it.Y, it.ox, it.oy, it.slot.toDouble()) } +
            scene.you.you!!.near.map { q -> DoubleArray(4) { q[it].toDouble() } } + listOf(doubleArrayOf(scene.you.r, scene.clock.y, scene.clock.ey)) +   // and you, and the clock under you
            scene.instruments.live.map { doubleArrayOf(it.x, it.y, it.v.at(t), it.v.to, it.capNow(t) ?: -1.0, it.dotR.at(t)) }   // and the instruments, their needles and rings
        val before = where()
        val tt = t   // all at one moment, so the sky's own turning doesn't count as a move
        for (m in on) {
            assertTrue("a touch on ${Sky.PL[m.j].first}'s glyph finds it", scene.bodyName(m.X + m.ox, m.Y + m.oy - m.f * 0.35, ppu, tt))
            assertEquals("the touch names ${Sky.PL[m.j].first}", m.id, scene.named)
            scene.touched(tt)
            Picture.draw(Canvas(lb), w, h, Picture.Frame(tt, dpr.toFloat(), null, scene))
            val now = where()
            for (i in before.indices) assertTrue("${if (i < scene.labels.marks.size) Sky.PL[i % Sky.PL.size].first else "the rune, the clock or an instrument"} moved when ${Sky.PL[m.j].first}'s name came up: ${before[i].joinToString()} to ${now[i].joinToString()}", before[i].contentEquals(now[i]))
        }
        assertFalse("empty glass names nothing", scene.bodyName(5.0, 5.0, ppu, tt))

        // For the eye: the whole screen a moment after a touch on Jupiter, its name up, the calibration square showing
        // and Recenter saying how it went.
        val jt = tt + 1000   // the sky a second on; the bodies may have turned with it by a hair
        scene.cal.set(true, jt - 10000); scene.cal.alpha(jt - 10000, false)
        scene.buttons.recentered("level", jt - 300)
        scene.touched(jt - 1000)
        val jm = scene.labels.marks[5]
        scene.bodyName(jm.X + jm.ox, jm.Y + jm.oy - jm.f * 0.35, ppu, jt - 500)
        val tb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        Picture.draw(Canvas(tb), w, h, Picture.Frame(jt, dpr.toFloat(), null, scene))
        FileOutputStream(Fixtures.picture("$tag-touch.png")).use { tb.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val sq = (oy + 822 * s0).toInt()
        val sr = (20 * s0).toInt()
        assertTrue("the calibration square draws", ((cx - sr)..(cx + sr)).any { x -> ((sq - sr)..(sq + sr)).any { y -> tb.getPixel(x, y) != Picture.GROUND } })
        val r = scene.buttons[Buttons.RECENTER].box
        assertTrue("Recenter sits at the top", r.top > 0 && r.bottom < oy && r.width() > 0)
        assertTrue("Recenter's words draw", (r.left.toInt()..r.right.toInt()).any { x -> (r.top.toInt()..r.bottom.toInt()).any { y -> tb.getPixel(x, y) != Picture.GROUND } })
        assertTrue("nothing draws a border round it (plain words)", (r.left.toInt()..r.right.toInt()).none { tb.getPixel(it, r.top.toInt()) != Picture.GROUND })
        assertEquals("Level", scene.buttons[Buttons.RECENTER].text)
        assertEquals(Buttons.RECENTER, scene.buttons.at(r.centerX(), r.centerY(), dpr.toFloat())?.id)
        println("glass: buttons " + scene.buttons.row.joinToString { "${it.id} ${it.box}" })
        // "Level" came up 300 ms ago, so Mirror and AR are still gliding (Buttons.GLIDE): measure where they're headed
        val mb = scene.buttons[Buttons.MIRROR]; val ab = scene.buttons[Buttons.AR]
        assertTrue("Mirror glides while Recenter's words change width", scene.buttons.moving(jt))
        assertEquals("the same space between every pair of words", mb.to - r.right, ab.to - (mb.to + mb.box.width()), 0.5f)
    }
}
