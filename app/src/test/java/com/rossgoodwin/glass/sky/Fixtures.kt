package com.rossgoodwin.glass.sky

import org.json.JSONObject
import java.io.File

/*
 * Where the sky's tests find their answer files and leave their pictures. Unit tests run in app/.
 *   - sample-flight.json: the page's own answers for its sample flight and five others (where it put each body, the
 *     zodiac, the houses, the rune, the clock, the instruments and the galaxy on its 1000-unit glass)
 *   - twins/: the answer files Glass for iOS is checked against, copied by hand, so both apps hold the same answers
 *   - build/glass-pictures/: what the picture tests draw, for the eye; nothing reads them back
 */
internal object Fixtures {
    val SAMPLE = File("src/test/resources/sample-flight.json")
    fun twin(name: String) = File("src/test/resources/twins/$name")
    fun picture(name: String): File { val d = File("build/glass-pictures"); d.mkdirs(); return File(d, name) }

    /** Every flight in an answer file: the sample's own, then the others, each with the angle filled in. */
    fun flights(all: JSONObject): List<JSONObject> {
        val fl = all.getJSONArray("flights")
        return listOf(all) + (0 until fl.length()).map { fl.getJSONObject(it).also { f -> if (!f.has("tilt")) f.put("tilt", all.optDouble("tilt", 90.0)) } }
    }
}
