package com.rossgoodwin.glass.core.transit

/*
 * The certificate beside the flight's picture: when its card comes up, the few figures the card shows, and the name
 * of the file it is shared as. A trip is never kept on its own: while the flight kept is holding at the end of its
 * plan, `Flight.trip` gives the same trip back each time. From TransitCertificateDesk.swift.
 */

/** One figure on the card: the sheet's own label and the sheet's own text for it. */
data class CertificateFact(val label: String, val value: String)

/**
 * The card's figures, in the sheet's order: from, to, the distance flown, the time by the Solar System's clock, and
 * how far the craft's clock fell behind. Each is worded and formatted as the sheet has it.
 */
fun Certificate.facts(trip: Trip, sky: TransitSky, words: Certificate.Words = Certificate.Words.draft): List<CertificateFact> {
    val f = Certificate.Figures.of(trip, sky, words)
    return listOf(
        CertificateFact(words.from, f.from),
        CertificateFact(words.to, f.to),
        CertificateFact(words.flown, f.km),
        CertificateFact(words.elapsed, f.elapsed),
        CertificateFact(words.lag, f.lag),
    )
}

/**
 * The trip the craft completed while nobody was looking, if it did: the flight as it stands now has a trip that the
 * flight as it was kept did not have. A trip the kept flight already had was shown when it happened, so null. With no
 * flight kept there is nothing to compare, and any trip found is given.
 */
fun Certificate.completed(kept: Flight?, now: Flight): Trip? {
    val trip = now.trip ?: return null
    val before = kept?.trip
    if (before != null && before.serial == trip.serial && before.arrived == trip.arrived) return null
    return trip
}

/**
 * The file's name with the trip's number in it. `template` holds {serial}. Anything a file's name cannot carry is
 * taken out, so a template's slip can never reach a share sheet as a path.
 */
fun Certificate.fileName(template: String, trip: Trip): String {
    val name = filled(template, mapOf("serial" to hex(trip.serial)))
    return name.filter { it != '/' && it != ':' && it != '\\' && it != '\n' && it != '\r' && it != '\u0000' }
}
