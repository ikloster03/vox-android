package fixtures.legacy

/**
 * Intentionally complex legacy method used to prove baseline inventory:
 * known findings are inventoried and do not fail the ratchet.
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
}
