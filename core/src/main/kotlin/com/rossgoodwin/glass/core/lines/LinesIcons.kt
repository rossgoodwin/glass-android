package com.rossgoodwin.glass.core.lines

// Lines: the pictures, ported from the iOS app's GlassCore (which ported them from the page). Each passage of the
// story is told a second time in the frame, as a row of small pictures picked from its own words.
//
// A picture is drawn on a 24 by 24 grid with a round pen. Each is a list of parts, "motion|path": a part with a
// motion moves by itself for good (LinesMotion), and a part that starts with "*" is filled.
//
// pick(words) reads a passage one word at a time. A word that has a picture adds it (WORDS: the first pattern that
// fits wins). A number becomes itself. The end of a sentence leaves a stop. A picture already in the last three is
// not repeated. Anything the passage puts "outside" or "beyond" something (or opens a sentence with "Past") is marked
// out, to the end of the sentence, and the print draws those past the edge of the frame.
//
// The page works on JavaScript strings, which are UTF-16 code units, and so are Kotlin's: a Char here is one of the
// page's code units. JavaScript's \s and \b are written out: \s is every Unicode space the language names, \b counts
// only A to Z, a to z, 0 to 9 and _ as word characters.
object LinesIcons {
    /** Every picture, in the page's order: its name and its parts. (Swift: an array of (name, parts) tuples; here Pairs.) */
    val ICON: List<Pair<String, List<String>>> = listOf(
        "walker" to listOf("|M12 2.6a2 2 0 1 0 .01 0", "|M12 6.8v7.4", "swR|M12 9l-3.6 2.4", "swL|M12 9l3.6 2.4", "swR|M12 14.2l-3.4 6.6", "swL|M12 14.2l3.4 6.6"),
        "runner" to listOf("|M14 2.6a2 2 0 1 0 .01 0", "|M13.4 6.8l-2 7", "swR|M12.8 8.6l-4.4 1", "swL|M12.8 8.6l4.2 2.6", "swR|M11.4 13.8l-5 5.4", "swL|M11.4 13.8l4.6 2.2v4.8", "drift|M2.5 8h3M2 12h3.5M3 16h2.5"),
        "person" to listOf("bob|M12 2.6a2 2 0 1 0 .01 0", "|M12 6.8v7.6M12 14.4l-2.8 6.6M12 14.4l2.8 6.6", "swR|M12 8.8l-3.8 4", "swL|M12 8.8l3.8 4"),
        "magus" to listOf("bob|M12 6.4a1.9 1.9 0 1 0 .01 0M9 5.4l3-4.2 3 4.2z", "|M12 10.4v5.6M12 16l-2.6 5M12 16l2.6 5M12 12l-3.2 2.4", "sway|M17.5 21.5V7.5M12 12l5.5 1"),
        "sit" to listOf("bob|M9.5 3.2a2 2 0 1 0 .01 0", "|M9.5 7.4v6.8h6.2v6.8", "swR|M9.5 9.6l4.6 2.6", "|M5 21.5h15"),
        "road" to listOf("|M4.5 21.5L10 3.5M19.5 21.5L14 3.5", "flow|M12 21.5V3.5"),
        "path" to listOf("flow|M6 21.5c0-5.5 12-6 12-11s-9-3.5-9-7.5"),
        "question" to listOf("bob|M8.4 8.2a3.6 3.6 0 1 1 5.6 3c-1.3.9-2 1.7-2 3.3", "pulse|M12 18.6v.4"),
        "eye" to listOf("|M2.5 12s3.5-6 9.5-6 9.5 6 9.5 6-3.5 6-9.5 6-9.5-6-9.5-6z", "blink|M12 9.3a2.7 2.7 0 1 0 .01 0"),
        "lines" to listOf("pulse|M7 4.5h10M19.5 7v10M17 19.5H7M4.5 17V7"),
        "lamp" to listOf("|M12 21.5V9.5M9.5 21.5h5M9.2 9.5h5.6l-1-4.2h-3.6z", "flick|M12 3v-1.2M6.6 5l-1-.9M17.4 5l1-.9M5.4 8.6H4M18.6 8.6H20"),
        "candle" to listOf("|M10 21.5v-9.5h4v9.5zM12 12v-1.6", "flick|M12 9.8c-1.5-1.3-1.2-3.2 0-5.2 1.2 2 1.5 3.9 0 5.2z"),
        "hand" to listOf("sway|M7.2 13.6V6.6a1.3 1.3 0 0 1 2.6 0V11M9.8 6V4.6a1.3 1.3 0 0 1 2.6 0V11M12.4 5.8a1.3 1.3 0 0 1 2.6 0V11.6M15 8.4a1.3 1.3 0 0 1 2.6 0v6.4c0 3.6-2.2 6.2-5.6 6.2-2.6 0-4.1-1.2-5.3-3.2l-2-3.6c-.6-1.1.8-2.2 1.7-1.3l.8.9"),
        "bridge" to listOf("|M2 11.5h20M2 8.5h20M5.5 8.5v3M9.5 8.5v3M14.5 8.5v3M18.5 8.5v3M5 11.5v6M19 11.5v6M5 16c3.5-3.4 10.5-3.4 14 0", "flow|M2 21c2.2-1.3 4.4 1.3 6.6 0s4.4-1.3 6.6 0 4.4 1.3 6.8 0"),
        "water" to listOf("flow|M2 7.5c2.5-2 5 2 7.5 0s5-2 7.5 0 3.5 1 5 0", "flow|M2 12.5c2.5-2 5 2 7.5 0s5-2 7.5 0 3.5 1 5 0", "flow|M2 17.5c2.5-2 5 2 7.5 0s5-2 7.5 0 3.5 1 5 0"),
        "grass" to listOf("|M2 20.5h20", "sway|M4.5 20.5l.9-5M7 20.5v-6.2", "sway|M10.5 20.5l-1-5.4M12.8 20.5l.8-6.6", "sway|M16 20.5v-5.6M18.6 20.5l1-4.6"),
        "tree" to listOf("|M12 21.5v-8", "sway|M12 13.5c-4 0-6.5-2.4-6.5-5.4S8.4 2.6 12 2.6s6.5 2.4 6.5 5.5-2.5 5.4-6.5 5.4zM12 13.5V9M12 10.6l2.4-2"),
        "cloud" to listOf("drift|M7 17a4 4 0 0 1-.5-8 5.5 5.5 0 0 1 10.6-1.2A4.6 4.6 0 0 1 17.5 17z"),
        "rain" to listOf("drift|M7 11.6a3.3 3.3 0 0 1-.3-6.6 4.6 4.6 0 0 1 8.8-1 3.8 3.8 0 0 1 1 7.6z", "fall|M8 14.5l-1.6 6.5M12 14.5l-1.6 6.5M16 14.5l-1.6 6.5"),
        "storm" to listOf("drift|M7 10.6a3.3 3.3 0 0 1-.3-6.6 4.6 4.6 0 0 1 8.8-1 3.8 3.8 0 0 1 1 7.6z", "blink|M12.6 10.6l-3.4 5.6h3.4l-1.6 5.3 5-7h-3.4l1.6-3.9"),
        "fence" to listOf("|M2 10.5h20M2 16h20", "sway|M4.5 6.5v15", "sway|M12 6.5v15", "sway|M19.5 6.5v15"),
        "gate" to listOf("|M3.5 4.5v17M20.5 4.5v17", "sway|M3.5 8h17M3.5 18h17M3.5 18l17-10M12 8v10"),
        "wire" to listOf("|M2 12h20", "pulse|M6 9.6l2 4.8M8 9.6l-2 4.8", "pulse|M15 9.6l2 4.8M17 9.6l-2 4.8"),
        "house" to listOf("|M3 11.5l9-7.6 9 7.6M5.5 9.6V21.5h13V9.6M10 21.5v-6h4v6", "rise|M16.5 4.6c1-1-1-1.8 0-3"),
        "window" to listOf("|M5 4h14v16.5H5zM12 4v16.5M5 12h14", "flick|M2.5 8.5h-1M2.5 15.5h-1M21.5 8.5h1M21.5 15.5h1"),
        "door" to listOf("|M4 21.5h16M6.5 21.5V3h11v18.5", "sway|M6.5 3l7 2.2v16.3M11.4 12.6v.6"),
        "ladder" to listOf("bob|M8 2.5v19M16 2.5v19M8 6.5h8M8 10.5h8M8 14.5h8M8 18.5h8"),
        "bed" to listOf("|M3 20.5V9.5M3 14h18v6.5M21 14v-1.5a2 2 0 0 0-2-2h-8V14M3 17.5h18", "bob|M6.6 10.2a1.4 1.4 0 1 0 .01 0", "rise|M15 3h3.6l-3.6 3.6h3.6"),
        "stove" to listOf("|M5 9.5h14v12H5zM5 13.5h14M9 17h6M8 9.5V6.5h8v3", "rise|M10 4.2c-1-1 1-1.6 0-2.6", "rise|M14 4.2c-1-1 1-1.6 0-2.6"),
        "bowl" to listOf("|M4 11.5h16c0 4.8-3.5 8-8 8s-8-3.2-8-8zM8.5 21.5h7", "rise|M9.5 8.6c-1.1-1 1.1-1.8 0-3", "rise|M14 8.6c-1.1-1 1.1-1.8 0-3"),
        "cup" to listOf("|M5 8.5h11v6a5 5 0 0 1-5 5h-1a5 5 0 0 1-5-5zM16 10.5h1.6a2.2 2.2 0 0 1 0 4.4H16M4 21.5h13", "rise|M9 5.8c-1-1 1-1.6 0-2.8", "rise|M12.6 5.8c-1-1 1-1.6 0-2.8"),
        "pan" to listOf("|M3.5 11h12c0 3.3-2.6 5.6-6 5.6s-6-2.3-6-5.6zM15.2 12l6.3-2.4", "rise|M7.5 8c-1-1 1-1.6 0-2.8", "rise|M11 8c-1-1 1-1.6 0-2.8"),
        "tower" to listOf("|M8 21.5V7.5h8v14M6.5 7.5h11M8 7.5V4h2v1.6h1.5V4h1v1.6H14V4h2v3.5M6 21.5h12", "flick|M12 11v3.4"),
        "stairs" to listOf("bob|M2.5 21.5h4.2v-4.2h4.2v-4.2h4.2V8.9h4.2V4.7h2.2"),
        "rail" to listOf("|M2.5 8.5h19M2.5 21h19", "sway|M5.5 8.5V21M9.8 8.5V21M14.2 8.5V21M18.5 8.5V21"),
        "photo" to listOf("|M3.5 5h17v14h-17z", "pulse|M3.5 16.4l5-5 4.2 4.2 3-2.6 4.8 4M15.6 8.2a1.2 1.2 0 1 0 .01 0"),
        "chair" to listOf("bob|M7 3v18.5M7 12.5h10v9M7 16.8h10"),
        "car" to listOf("|M2.5 16.5V13l2.6-.9L7.6 7.5h8.6l2.6 4.6 2.7.9v3.5M9.8 16.5h4.4M9 11.6l1-2.5h4.8l1.2 2.5z", "spin|M7.5 14.2a2.3 2.3 0 1 0 .01 0M7.5 14.2v4.6", "spin|M16.5 14.2a2.3 2.3 0 1 0 .01 0M16.5 14.2v4.6"),
        "key" to listOf("sway|M7 8.5a3.5 3.5 0 1 0 .01 0M10.5 12H21M17 12v3M20 12v2.4"),
        "bicycle" to listOf("|M6 16l3.6-7.6h6.2L18 16M9.6 8.4L13 16H6M8.4 6.2h2.6M15.8 8.4l-.9-2.4h2.2", "spin|M6 12a4 4 0 1 0 .01 0M6 12v8", "spin|M18 12a4 4 0 1 0 .01 0M18 12v8"),
        "dog" to listOf("|M6 12.5h9.5l2.5-3 2.5 1-1 3-2.5.5V21M6 12.5V21M9.5 15v6M14.5 15v6", "swR|M6 12.5L3.2 9.6", "blink|M18.6 10.8v.4"),
        "moth" to listOf("|M12 7.5v10M12 7.5l-1.6-2.4M12 7.5l1.6-2.4", "pulse|M12 12C9.4 5.8 3.5 6.4 3.5 10.4s5.6 4 8.5 1.6zM12 12c2.6-6.2 8.5-5.6 8.5-1.6s-5.6 4-8.5 1.6z"),
        "bird" to listOf("bob|M2.5 12.5c3.4-4.6 6.6-4.6 9.5 0 2.9-4.6 6.1-4.6 9.5 0"),
        "note" to listOf("bob|M6 3h9l3 3v15.5H6zM15 3v3h3M9 10.5h6M9 13.5h6M9 16.5h3.6"),
        "fire" to listOf("flick|M12 21c-3.6 0-6-2.5-6-5.6 0-3.3 2.8-4.9 3.3-8.4 1.9 1 2.9 2.8 2.9 4.4.9-.6 1.5-1.7 1.6-3 2.4 1.9 4.2 4.3 4.2 7 0 3.1-2.4 5.6-6 5.6z", "|M4.5 21.5h15", "rise|M17.5 5v.4M6.5 7v.4"),
        "tent" to listOf("bob|M12 4L2.5 20.8h19zM12 11.5l-4 9.3M12 11.5l4 9.3M12 4V2.2"),
        "stick" to listOf("sway|M5 19.5L19 5M5 19.5l.9-3.9 3 3z"),
        "stone" to listOf("bob|M3.5 19.5l2.6-7 5-3 6.2 1.5 3.2 6-1.6 2.5z"),
        "boat" to listOf("sway|M3 13h18l-3 6H6zM12 13V3.5M12 4.5l5.4 6.2H12", "flow|M2 21.8c2.2-1.2 4.4 1.2 6.6 0s4.4-1.2 6.6 0 4.4 1.2 6.8 0"),
        "light" to listOf("pulse|M12 8.4a3.6 3.6 0 1 0 .01 0", "flick|M12 2.5v2.6M12 18.9v2.6M2.5 12h2.6M18.9 12h2.6M5.3 5.3l1.8 1.8M16.9 16.9l1.8 1.8M5.3 18.7l1.8-1.8M16.9 7.1l1.8-1.8"),
        "dawn" to listOf("|M2.5 18.5h19M6.4 18.5a5.6 5.6 0 0 1 11.2 0", "flick|M12 9.6V7M5.4 12.2L3.6 10.4M18.6 12.2l1.8-1.8", "flow|M5 21.5h14"),
        "night" to listOf("|M19.5 14.6A8.2 8.2 0 0 1 9.4 4.5a8.2 8.2 0 1 0 10.1 10.1z", "blink|M16.5 4.8v.4", "blink|M20 8.6v.4"),
        "stars" to listOf("blink|M6 6v.4M18.5 15v.4", "blink|M12.5 10.5v.4M8 17.5v.4", "pulse|M17 3.6v4.4M14.8 5.8h4.4"),
        "swim" to listOf("bob|M7 7a2 2 0 1 0 .01 0M9.4 11.6l5-2.6 3.4 3.2", "flow|M2 16c2.5-2 5 2 7.5 0s5-2 7.5 0 3.5 1 5 0", "flow|M2 20.5c2.5-2 5 2 7.5 0s5-2 7.5 0 3.5 1 5 0"),
        "falls" to listOf("|M2.5 5.5h9v16M11.5 5.5h10", "fall|M14.2 5.5v16", "fall|M17 5.5v16", "fall|M19.8 5.5v16"),
        "drop" to listOf("|M2.5 6.5h9v15", "bob|M17 5.5v12.5M13.4 14.4L17 18l3.6-3.6"),
        "cart" to listOf("|M3 7.5h14v7.5H3zM17 12.5h5", "spin|M7.5 15a3.2 3.2 0 1 0 .01 0M7.5 15v6.4M4.3 18.2h6.4"),
        "sign" to listOf("|M12 21.5V3.5M9 21.5h6", "sway|M12 5.5h6.6l2 2-2 2H12M12 11.5H5.4l-2 2 2 2H12"),
        "voice" to listOf("bob|M3.5 4.5h17v10.5h-9.6l-4.2 4.2v-4.2H3.5z", "blink|M8.4 9.8v.4", "blink|M12 9.8v.4", "blink|M15.6 9.8v.4"),
        "ear" to listOf("|M8 15.4c-1.6-1.6-2.6-3.6-2.6-6.2A6.6 6.6 0 0 1 18.6 9c0 3-2 4.1-3 5.6-.8 1.2-.6 3-1.8 4.3-1.5 1.6-4.3.8-4.8-1.5M9.4 9.6a2.6 2.6 0 0 1 5.2 0c0 1.5-1.6 2-2 3", "blink|M20.5 5.5c1.2 2.2 1.2 5 0 7.2"),
        "face" to listOf("|M12 3.5a8.5 8.5 0 1 0 .01 0", "blink|M9 9.8v.8M15 9.8v.8", "pulse|M8.4 14.4c1.8 2.2 5.4 2.2 7.2 0"),
        "boot" to listOf("bob|M9 3v10.4l-4.2 3.8v3.3h14.4v-3c0-2.2-2.4-3.6-5.2-4.2V3z"),
        "clock" to listOf("|M12 3.5a8.5 8.5 0 1 0 .01 0M12 12h3.6", "spin|M12 12V6.4M12 12v.01"),
        "heat" to listOf("rise|M7 20c-1.6-2 1.6-4 0-6s1.6-4 0-6", "rise|M12 20c-1.6-2 1.6-4 0-6s1.6-4 0-6", "rise|M17 20c-1.6-2 1.6-4 0-6s1.6-4 0-6"),
        "wet" to listOf("bob|M12 3.2c3.5 4.6 6 7.4 6 10.6a6 6 0 0 1-12 0c0-3.2 2.5-6 6-10.6z", "fall|M4 15v5M20 15v5"),
        "camera" to listOf("|M3 8h4.2l1.5-2.6h6.6L16.8 8H21v11.5H3z", "pulse|M12 10a3.6 3.6 0 1 0 .01 0"),
        "left" to listOf("drift|M20.5 12H3.5M9.5 6l-6 6 6 6"),
        "right" to listOf("drift|M3.5 12h17M14.5 6l6 6-6 6"),
        "up" to listOf("bob|M12 20.5v-17M6 9.5l6-6 6 6"),
        "down" to listOf("bob|M12 3.5v17M6 14.5l6 6 6-6"),
        "back" to listOf("drift|M20.5 18v-4.5a5 5 0 0 0-5-5H4M8.5 4l-4.5 4.5L8.5 13"),
        "yes" to listOf("pulse|M4.5 12.8l5 5L19.5 6.6"),
        "no" to listOf("pulse|M6 6l12 12M18 6L6 18"),
        "none" to listOf("pulse|M12 4.5a7.5 7.5 0 1 0 .01 0M6.2 19L17.8 5"),
        "all" to listOf("blink|M6 6v.5M12 6v.5M18 6v.5", "blink|M6 12v.5M12 12v.5M18 12v.5", "blink|M6 18v.5M12 18v.5M18 18v.5"),
        "hat" to listOf("bob|M3.5 17.5h17M7 17.5V10a5 5 0 0 1 10 0v7.5"),
        "coin" to listOf("pulse|M12 4a8 8 0 1 0 .01 0M12 7.6v8.8M9.8 9.8h3.4a1.7 1.7 0 0 1 0 3.4H9.8"),
        "knife" to listOf("sway|M4 20l3.4-3.4M7.4 16.6L19.5 4.5c1 3.2 0 6.4-2.2 8.6l-6 4.5z"),
        "rope" to listOf("sway|M12 2c-3.2 2.2 3.2 4.4 0 6.6s3.2 4.4 0 6.6 3.2 4.4 0 6.6"),
        "hurt" to listOf("pulse|M12 4a8 8 0 1 0 .01 0M12 8.2v7.6M8.2 12h7.6"),
        "egg" to listOf("bob|M12 3.5c3.6 0 6 5.6 6 9.6a6 6 0 0 1-12 0c0-4 2.4-9.6 6-9.6z"),
        "stop" to listOf("*|M12 10.6a1.4 1.4 0 1 0 .01 0"),
    )
    internal val byName: Map<String, List<String>> = ICON.toMap()

    /**
     * The word rules, in the page's order, each as the page writes its pattern and the picture it gives. (Pairs.)
     * They are the story's own words, so they travel with the story and not in this source: `words(text)` reads them
     * from the file kept beside the story (a JSON list of [pattern, picture] pairs). Until it has, no word has a
     * picture, and a passage gives its numbers and nothing else.
     */
    @Volatile var WORDS: List<Pair<String, String>> = emptyList(); private set
    @Volatile internal var rules: List<Pair<Pattern, String>> = emptyList(); private set

    /** Reads the word rules. Throws on a file of another shape, and leaves the rules as they were. */
    fun words(text: String) {
        val rows = LinesJSON.parse(text).array ?: throw IllegalArgumentException("the word rules are not a list")
        val words = rows.map { r ->
            val p = r[0]?.string; val k = r[1]?.string
            require(p != null && k != null && r.array?.size == 2 && k in byName) { "a word rule of another shape" }
            p to k
        }
        val made = words.map { Pattern(it.first) to it.second }
        WORDS = words; rules = made
    }

    internal val NUM: Map<String, Int> = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8,
        "nine" to 9, "ten" to 10, "eleven" to 11, "twenty" to 20, "thirty" to 30, "forty" to 40,
        "ninety" to 90, "hundred" to 100,
    )
    /** The first to go when a passage has too many. */
    internal val COMMON: Set<String> = setOf("walker", "person", "voice", "eye", "no", "clock", "back", "left", "right")

    /**
     * A picked picture: its name ("#12" for a number, "stop" for a sentence's end), and `out` -1 or 1 when it sits
     * past the frame's left or right edge, 0 inside.
     */
    data class Pick(val k: String, val out: Int = 0)

    /** One part of a picture: its motion ("" for none), whether it is filled, and its path on the 24 grid. */
    data class Part(val m: String, val fill: Boolean, val d: String)

    val names: List<String> get() = ICON.map { it.first }

    /**
     * The picture a word gives: "#n" for a number (its digits, or a number word), a picture's name, or null.
     * (The page looks the number words up in a plain object, so the word "constructor" finds the object's own
     * constructor there and comes back as a "number"; no passage holds it, and here, as on iOS, it gives null.)
     */
    fun of(word: String): String? {
        if (word.isNotEmpty() && word.all { it.code in 48..57 }) return "#$word"
        NUM[word]?.let { return "#$it" }
        for ((p, k) in rules) if (p.matches(word)) return k
        return null
    }

    /** parts(name): the picture's parts, or null for a name with no picture. */
    fun parts(name: String): List<Part>? = byName[name]?.map { p ->
        val q = p.indexOf('|')
        val m = p.substring(0, q)
        Part(if (m == "*") "" else m, m == "*", p.substring(q + 1))
    }

    // ---- the browser's \s and \b, written out
    /** JavaScript's \s: WhiteSpace and LineTerminator. */
    internal fun space(c: Char): Boolean = when (c.code) {
        0x09, 0x0A, 0x0B, 0x0C, 0x0D, 0x20, 0xA0, 0x1680, 0x2028, 0x2029, 0x202F, 0x205F, 0x3000, 0xFEFF -> true
        in 0x2000..0x200A -> true
        else -> false
    }

    /** A word character for JavaScript's \b (without the u flag): A to Z, a to z, 0 to 9 and _. */
    internal fun wordChar(c: Char): Boolean = c.code in 65..90 || c.code in 97..122 || c.code in 48..57 || c.code == 95

    /** /(?<=[.?!:])\s+/ as String.split uses it: each run of spaces that starts just after . ? ! or : is a cut. */
    internal fun sentences(s: String): List<String> {
        val out = ArrayList<String>()
        var from = 0
        var i = 0
        while (i < s.length) {
            if (space(s[i]) && i > 0 && s[i - 1].code.let { it == 46 || it == 63 || it == 33 || it == 58 }) {
                var j = i
                while (j < s.length && space(s[j])) j++
                out.add(s.substring(from, i))
                from = j; i = j
            } else i++
        }
        out.add(s.substring(from))
        return out
    }

    /** /\bleft\b/.test(s) */
    internal fun hasLeft(s: String): Boolean {
        if (s.length < 4) return false
        for (i in 0..(s.length - 4)) {
            if (!s.startsWith("left", i)) continue
            if ((i == 0 || !wordChar(s[i - 1])) && (i + 4 == s.length || !wordChar(s[i + 4]))) return true
        }
        return false
    }

    /** String.prototype.toLowerCase, as code units (no locale's own rules). */
    internal fun lower(s: String): String = s.lowercase(java.util.Locale.ROOT)

    /** pick(text, max): the pictures for a passage, in order. max 0 means the page's 12. */
    fun pick(text: String, max: Int = 0): List<Pick> {
        val out = ArrayList<Pick>()
        val ss = sentences(text)
        for ((s, sentence) in ss.withIndex()) {
            val low = lower(sentence)
            // .replace(/[’]/g, "'").split(/[^a-z0-9']+/).filter(Boolean)
            val words = ArrayList<String>()
            val cur = StringBuilder()
            for (c0 in low) {
                val c = if (c0.code == 0x2019) 39 else c0.code
                if (c in 97..122 || c in 48..57 || c == 39) cur.append(c.toChar())
                else if (cur.isNotEmpty()) { words.add(cur.toString()); cur.setLength(0) }
            }
            if (cur.isNotEmpty()) words.add(cur.toString())
            var outside = 0
            var got = 0
            val side = if (hasLeft(low)) -1 else 1
            for ((wi, w) in words.withIndex()) {
                if (w == "outside" || w == "beyond" || (w == "past" && wi == 0)) { outside = side; continue }
                val k = of(w) ?: continue
                if (outside != 0 && k == "walker") continue   // the walker is never the thing outside
                var j = out.size - 1
                var seen = 0
                var again = false
                while (j >= 0 && seen < 3) {
                    if (out[j].k != "stop") { seen++; if (out[j].k == k) { again = true; break } }
                    j--
                }
                if (again) continue
                out.add(Pick(k, outside)); got++
            }
            if (got != 0 && s < ss.size - 1) out.add(Pick("stop"))
        }
        while (out.isNotEmpty() && out.last().k == "stop") out.removeAt(out.size - 1)
        val most = if (max != 0) max else 12
        fun count() = out.count { it.k != "stop" }
        // too many: the common ones go first, from the front, then whatever comes earliest
        var pass = 0
        while (pass < 2 && count() > most) {
            var i = 0
            while (i < out.size && count() > most) {
                if (out[i].k == "stop" || (pass == 0 && out[i].k !in COMMON)) { i++; continue }
                out.removeAt(i)
            }
            pass++
        }
        // no two stops in a row, and none at either end
        return out.filterIndexed { i, o -> o.k != "stop" || (i > 0 && i < out.size - 1 && out[i - 1].k != "stop") }
    }

    /**
     * One of WORDS' patterns, read from the page's own source: "^(alt|alt|...)$", each alternative letters, digits
     * and apostrophes, any of them made optional by a "?" after it. Matched against a whole word.
     */
    internal class Pattern(source: String) {
        /** Each alternative: its code units, each with whether it is optional. */
        val alts: List<List<Pair<Char, Boolean>>>

        init {
            require(source.length >= 4 && source.startsWith("^(") && source.endsWith(")$")) { "a pattern of another shape: $source" }
            val alts = ArrayList<ArrayList<Pair<Char, Boolean>>>()
            alts.add(ArrayList())
            for (c in source.substring(2, source.length - 2)) {
                if (c == '|') alts.add(ArrayList())
                else if (c == '?') { val l = alts.last().removeAt(alts.last().size - 1); alts.last().add(l.first to true) }
                else {
                    require(c.code in 97..122 || c.code in 48..57 || c.code == 39) { "a pattern of another shape: $source" }
                    alts.last().add(c to false)
                }
            }
            this.alts = alts
        }

        fun matches(w: String): Boolean = alts.any { fits(it, 0, w, 0) }

        companion object {
            fun fits(p: List<Pair<Char, Boolean>>, pi: Int, w: String, wi: Int): Boolean {
                if (pi == p.size) return wi == w.length
                val (c, opt) = p[pi]
                if (wi < w.length && w[wi] == c && fits(p, pi + 1, w, wi + 1)) return true
                return opt && fits(p, pi + 1, w, wi)
            }
        }
    }
}
