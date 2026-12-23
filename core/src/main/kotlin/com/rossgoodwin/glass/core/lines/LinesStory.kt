package com.rossgoodwin.glass.core.lines

// A reader for the story file (story.json), ported from the iOS app's GlassCore. The file is written by the page's
// own build from the same sources as the page; the app holds no words of its own beyond it.
//
// Markup arrives as runs (a list of small objects): {"t"} words, {"link", "href", "mark"}, {"em"}, {"fig"} a figure
// from figs, {"sup"} and {"live"} inside a figure's rows. Run keeps them as they come, for the screens to draw.
//
// The maps (nodes, ends, ui, songs) keep the file's order; the Swift's dictionaries keep none.
class LinesStory(val json: LinesJSON) {
    data class Run(val kind: String, val text: String, val href: String? = null, val mark: String? = null, val em: Boolean = false)

    /**
     * A song on the page: its name, its length as the page writes it, its note as runs, and its lyrics as parts (a
     * Pair: the part's name or null, then its lines).
     */
    class Song(val key: String, val name: String, val length: String, val note: List<Run>, val lyrics: List<Pair<String?, List<String>>>) {
        val seconds: Int
            get() {
                val p = length.split(":").filter { it.isNotEmpty() }
                return (p[0].toIntOrNull() ?: 0) * 60 + (p[1].toIntOrNull() ?: 0)
            }
    }

    data class Fork(val t: String, val a: String, val b: String, val i: List<String>?)

    /** A paragraph of the fable (P) or its question (Q): the Swift's cases .p and .q. */
    sealed class Fable {
        data class P(val text: String) : Fable()
        data class Q(val text: String) : Fable()
    }

    class Bad(val why: String) : Exception("story.json: $why")

    val fable: List<Fable>
    val howTitle: String
    val how: List<Run>
    /** The written forks by name ("" for the first), the endings of the first night, what comes after a walk. */
    val nodes: Map<String, Fork>
    val ends: Map<String, String>
    val after: LinesJSON
    val tags: String
    /** The road past the written part (its formulas over its words) and the tree that grows from both. */
    val road: LinesRoad
    val tree: LinesTree
    val noteTitle: String
    val note: List<List<Run>>
    val figs: LinesJSON
    /** The page's labels round the glass and the tree: over, tree, sofar, fork, walks, found, real, clear. */
    val ui: Map<String, String>
    val songLabel: String
    val songSay: String
    val songs: Map<String, Song>

    init {
        fun need(v: LinesJSON?, what: String): LinesJSON = v ?: throw Bad("no $what")
        fun str(v: LinesJSON?, what: String): String = v?.string ?: throw Bad("$what is not a string")
        fun arr(v: LinesJSON?, what: String): List<LinesJSON> = v?.array ?: throw Bad("$what is not a list")
        fun obj(v: LinesJSON?, what: String): List<Pair<String, LinesJSON>> = v?.obj ?: throw Bad("$what is not an object")

        fable = arr(json["fable"], "fable").map { val q = it["q"]?.string; if (q != null) Fable.Q(q) else Fable.P(str(it, "a fable paragraph")) }
        val howJ = need(json["how"], "how")
        howTitle = str(howJ["title"], "how.title")
        how = runs(howJ["p"])
        val told = need(json["story"], "story")
        val n = LinkedHashMap<String, Fork>()
        for ((k, v) in obj(told["nodes"], "story.nodes")) {
            n[k] = Fork(t = str(v["t"], "a fork's t"), a = str(v["a"], "a fork's a"), b = str(v["b"], "a fork's b"),
                        i = v["i"]?.let { pics -> arr(pics, "a fork's i").map { str(it, "a picture's name") } })
        }
        nodes = n
        val e = LinkedHashMap<String, String>()
        for ((k, v) in obj(told["ends"], "story.ends")) e[k] = str(v, "an ending")
        ends = e
        after = need(told["after"], "story.after")
        tags = str(told["tags"], "story.tags")
        road = LinesRoad(roadWords(need(json["road"], "road")))
        tree = LinesTree(road)
        val noteJ = need(json["note"], "note")
        noteTitle = str(noteJ["title"], "note.title")
        note = arr(noteJ["p"], "note.p").map { runs(it) }
        figs = need(json["figs"], "figs")
        val u = LinkedHashMap<String, String>()
        for ((k, v) in obj(json["ui"], "ui")) u[k] = str(v, "ui.$k")
        ui = u
        val sung = need(json["songs"], "songs")
        songLabel = str(sung["label"], "songs.label")
        songSay = str(sung["say"], "songs.say")
        val s = LinkedHashMap<String, Song>()
        for ((k, v) in obj(sung["each"], "songs.each")) {
            val lyrics = arr(v["lyrics"], "lyrics").map { part ->
                val name: String? = if (part[0]?.isNull == false) str(part[0], "a part's name") else null
                name to arr(part[1], "a part's lines").map { str(it, "a line") }
            }
            s[k] = Song(key = k, name = str(v["name"], "a song's name"), length = str(v["length"], "a song's length"),
                        note = runs(v["note"]), lyrics = lyrics)
        }
        songs = s
    }

    companion object {
        /** The story from the file's text. Throws LinesJSON.Bad for text that isn't JSON, Bad for a file with a part missing. */
        fun fromText(text: String): LinesStory = LinesStory(LinesJSON.parse(text))

        /** The road's words as the build writes them (KINDS, CLOSE, BRIDGE, RETURN, WRITTEN, DEPTH). */
        fun roadWords(r: LinesJSON): LinesRoad.Words {
            val written = r["WRITTEN"]?.int; val depth = r["DEPTH"]?.int; val k = r["KINDS"]?.array
            val c = r["CLOSE"]?.array; val bridge = r["BRIDGE"]?.string; val ret = r["RETURN"]?.string
            if (written == null || depth == null || k == null || c == null || bridge == null || ret == null)
                throw Bad("the road's words are not all there")
            val kinds = k.map { K ->
                val t = K["t"]?.string; val h = K["h"]?.string; val x0 = K["x"]?.get(0)?.string
                val x1 = K["x"]?.get(1)?.string; val ah = K["ah"]?.string; val ax = K["ax"]?.string
                // the mark is one letter ('f' or 'r'): one UTF-16 unit here, one character in the Swift
                if (t == null || h == null || x0 == null || x1 == null || x1.length != 1 || ah == null || ax == null)
                    throw Bad("a kind of trouble is not whole")
                LinesRoad.Kind(t = t, h = h, x = x0, xm = x1[0], ah = ah, ax = ax)
            }
            val close = c.map { it.string ?: throw Bad("a close is not a string") }
            return LinesRoad.Words(written = written, depth = depth, kinds = kinds, close = close, bridge = bridge, ret = ret)
        }

        fun runs(v: LinesJSON?): List<Run> {
            val a = v?.array ?: throw Bad("runs that are not a list")
            return a.map { r ->
                val t = r["t"]?.string
                if (t != null) return@map Run(kind = "t", text = t)
                val l = r["link"]?.string
                if (l != null) {
                    val mark = r["mark"]?.string
                    return@map Run(kind = "link", text = l, href = r["href"]?.string, mark = if (mark?.isEmpty() == false) mark else null,
                                   em = r["em"]?.bool ?: false)
                }
                for (k in listOf("em", "fig", "sup", "live")) {
                    val s = r[k]?.string
                    if (s != null) return@map Run(kind = k, text = s)
                }
                throw Bad("a run of no kind the app knows: ${r.shown}")
            }
        }
    }
}
