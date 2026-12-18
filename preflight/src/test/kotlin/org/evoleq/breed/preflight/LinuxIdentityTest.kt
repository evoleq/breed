package org.evoleq.breed.preflight

/** Synthetic procfs text keeps policy tests independent of the test host. */
internal fun testLinuxIdentity() {
    val policy = LinuxIdentity("41", "52")
    val fields = listOf(
        "Name: fixture", "Uid:\t41 41 41 41", "Gid: 52\t52\t52\t52", "Groups:\t ",
        "NoNewPrivs: 1", "Seccomp: 2", "Seccomp_filters: 2",
        "CapInh: 0000000000000000", "CapPrm: 0000000000000000", "CapEff: 0000000000000000",
        "CapBnd: 0000000000000000", "CapAmb: 0000000000000000"
    )
    val clean = identityStatus(fields)
    check(policy.acceptsPair(listOf(clean, clean)))
    check(!policy.acceptsPair(listOf(clean)))
    check(policy.acceptsPair(listOf(clean, clean + ("Seccomp_filters" to "3"))))
    check(!policy.acceptsPair(listOf(clean, clean + ("Seccomp_filters" to "1"))))
    for (name in clean.keys) {
        val bad = when (name) {
            "Uid" -> "41 41 0 41"
            "Gid" -> "52 52 52 0"
            "Groups" -> "53"
            "Seccomp", "NoNewPrivs", "Seccomp_filters" -> "0"
            else -> "0000000000000001"
        }
        val changed = clean + (name to bad)
        check(!policy.acceptsPair(listOf(clean, changed)))
        check(!policy.acceptsPair(listOf(changed, clean)))
        check(runCatching { identityStatus(fields.filterNot { it.startsWith("$name:") }) }.isFailure)
        check(runCatching { identityStatus(fields + "$name: $bad") }.isFailure)
    }
    for (invalid in listOf("0", "-1", "", " 41", "041", "4294967295", "wrong")) {
        check(runCatching { LinuxIdentity(invalid, "52") }.isFailure)
        check(runCatching { LinuxIdentity("41", invalid) }.isFailure)
    }
    println("PASS Linux identity policy, parent and child restrictions, missing and malformed evidence")
}
