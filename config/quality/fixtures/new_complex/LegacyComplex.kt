package fixtures.legacy

/**
 * Same legacy hotspot plus a newly introduced nested method that must be named
 * and blocked by the ratchet.
 */
class LegacyComplex {
    fun legacyHotspot(input: Int): Int {
        var x = input
        if (x > 0) {
            if (x > 1) {
                if (x > 2) {
                    if (x > 3) {
                        if (x > 4) {
                            x += 1
                        } else {
                            x += 2
                        }
                    } else {
                        x += 3
                    }
                } else {
                    x += 4
                }
            } else {
                x += 5
            }
        } else {
            x -= 1
        }
        return x
    }

    fun newlyAddedNestedBranch(flag: Boolean, value: Int): Int {
        var result = value
        if (flag) {
            if (result > 0) {
                if (result > 10) {
                    if (result > 20) {
                        if (result > 30) {
                            result += 1
                        } else {
                            result += 2
                        }
                    } else {
                        result += 3
                    }
                } else {
                    result += 4
                }
            } else {
                result -= 1
            }
        } else {
            result = 0
        }
        return result
    }
}
