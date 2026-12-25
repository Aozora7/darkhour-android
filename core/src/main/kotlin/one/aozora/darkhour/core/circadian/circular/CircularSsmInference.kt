package one.aozora.darkhour.core.circadian.circular

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Exact 2D circular-phase / switching-drift HMM forward-backward smoother and
 * causal forecast generator.
 *
 * All 24-hour branches coexist in the posterior `P(phase_t, drift_t | y_{1:T})`,
 * avoiding irreversible greedy branch-unwrapping failures during rapid scalloped
 * N24 sweeps while keeping steady N24 and entrained regimes stable.
 */
internal fun inferCircularSsmSegment(
    anchors: List<CircularSsmAnchor>,
    firstDay: Int,
    dataEndDay: Int,
    extraDays: Int,
    config: CircularSsmConfig,
): List<CircularSsmDayState> {
    val observedDays = dataEndDay - firstDay + 1
    if (observedDays <= 0) return emptyList()

    val grid = CircularSsmGrid(config)
    val kCount = grid.driftCount
    val mCount = grid.phaseCount
    val stateCount = kCount * mCount

    val anchorsByDay = anchors.groupBy(CircularSsmAnchor::dayNumber)
    val obsLik = arrayOfNulls<DoubleArray>(observedDays)
    for (t in 0 until observedDays) {
        val dayAnchors = anchorsByDay[firstDay + t]
        if (!dayAnchors.isNullOrEmpty()) {
            obsLik[t] = grid.observationLikelihood(dayAnchors)
        }
    }

    // Forward pass: alpha[t] stores P(d_t, phi_t | y_{0:t}) in row-major [k * M + m].
    val alpha = Array(observedDays) { DoubleArray(stateCount) }
    val scratchDrift = DoubleArray(stateCount)
    val causalDrifts = DoubleArray(observedDays)

    run {
        val p0 = alpha[0]
        val uniformPhase = 1.0 / mCount
        val lik0 = obsLik[0]
        var sum = 0.0
        for (k in 0 until kCount) {
            val base = k * mCount
            val dkPrior = grid.driftPrior[k] * uniformPhase
            if (lik0 != null) {
                for (m in 0 until mCount) {
                    val v = dkPrior * lik0[m]
                    p0[base + m] = v
                    sum += v
                }
            } else {
                for (m in 0 until mCount) {
                    p0[base + m] = dkPrior
                    sum += dkPrior
                }
            }
        }
        normalizeOrReset(p0, sum, grid)
        causalDrifts[0] = grid.expectedDrift(p0)
    }

    for (t in 1 until observedDays) {
        val prev = alpha[t - 1]
        val curr = alpha[t]
        grid.driftStepForward(prev, scratchDrift)
        grid.phaseStepForward(scratchDrift, curr)
        val lik = obsLik[t]
        var sum = 0.0
        if (lik != null) {
            for (k in 0 until kCount) {
                val base = k * mCount
                for (m in 0 until mCount) {
                    val v = curr[base + m] * lik[m]
                    curr[base + m] = v
                    sum += v
                }
            }
        } else {
            for (i in 0 until stateCount) sum += curr[i]
        }
        normalizeOrReset(curr, sum, grid)
        causalDrifts[t] = grid.expectedDrift(curr)
    }

    // Backward pass: beta buffers compute smoothed posteriors gamma_t.
    val beta = DoubleArray(stateCount) { 1.0 }
    val nextBeta = DoubleArray(stateCount)
    val scratchBeta = DoubleArray(stateCount)
    val phaseMarginal = DoubleArray(mCount)
    val driftMarginal = DoubleArray(kCount)

    val states = arrayOfNulls<CircularSsmDayState>(observedDays + extraDays)
    for (t in observedDays - 1 downTo 0) {
        val a = alpha[t]
        phaseMarginal.fill(0.0)
        driftMarginal.fill(0.0)
        var total = 0.0
        for (k in 0 until kCount) {
            val base = k * mCount
            var kSum = 0.0
            for (m in 0 until mCount) {
                val g = a[base + m] * beta[base + m]
                phaseMarginal[m] += g
                kSum += g
            }
            driftMarginal[k] = kSum
            total += kSum
        }
        val invTotal = if (total > 0.0) 1.0 / total else 0.0
        var cosSum = 0.0
        var sinSum = 0.0
        for (m in 0 until mCount) {
            val pm = phaseMarginal[m] * invTotal
            cosSum += pm * grid.cosPhase[m]
            sinSum += pm * grid.sinPhase[m]
        }
        val concentration = sqrt(cosSum * cosSum + sinSum * sinSum).coerceIn(0.0, 1.0)
        val phase = normalizeCircularHour(atan2(sinSum, cosSum) * 24.0 / (2.0 * PI))
        var drift = 0.0
        for (k in 0 until kCount) {
            drift += (driftMarginal[k] * invTotal) * grid.drifts[k]
        }
        states[t] = CircularSsmDayState(
            dayNumber = firstDay + t,
            phase = phase,
            drift = drift,
            concentration = concentration,
            isForecast = false,
        )

        if (t > 0) {
            val lik = obsLik[t]
            if (lik != null) {
                for (k in 0 until kCount) {
                    val base = k * mCount
                    for (m in 0 until mCount) {
                        scratchBeta[base + m] = beta[base + m] * lik[m]
                    }
                }
            } else {
                System.arraycopy(beta, 0, scratchBeta, 0, stateCount)
            }
            grid.phaseStepBackward(scratchBeta, nextBeta)
            grid.driftStepBackward(nextBeta, beta)
            var bSum = 0.0
            for (i in 0 until stateCount) bSum += beta[i]
            if (bSum > 0.0) {
                val invB = 1.0 / bSum
                for (i in 0 until stateCount) beta[i] *= invB
            } else {
                beta.fill(1.0)
            }
        }
    }

    // Causal forecast beyond the last observed day.
    if (extraDays > 0) {
        val edgeState = checkNotNull(states[observedDays - 1])
        val edgeAlpha = alpha[observedDays - 1]
        var entrainedProb = 0.0
        for (k in 0 until kCount) {
            if (abs(grid.drifts[k]) <= ENTRAINED_DRIFT_THRESHOLD) {
                val base = k * mCount
                for (m in 0 until mCount) entrainedProb += edgeAlpha[base + m]
            }
        }
        entrainedProb = entrainedProb.coerceIn(0.0, 1.0)

        val historyStart = max(0, observedDays - FORECAST_HISTORY_LOOKBACK_DAYS)
        val histDrift = medianOfRange(causalDrifts, historyStart, observedDays)
        val dEdge = edgeState.drift
        val sustainableMax = max(config.forecastFastCap, min(2.0, histDrift))
        val sustainableMin = min(-0.50, max(-1.5, histDrift))
        val dCap = dEdge.coerceIn(sustainableMin, sustainableMax)
        val entrainedLock = ((entrainedProb - 0.30) / 0.55).coerceIn(0.0, 1.0)
        val nonEntrainedTarget = (1.0 - config.forecastHistoryBlend) * dCap +
            config.forecastHistoryBlend * histDrift
        val dTarget = entrainedLock * dCap + (1.0 - entrainedLock) * nonEntrainedTarget

        var curPhase = edgeState.phase
        for (h in 1..extraDays) {
            val decay = exp(-h / config.forecastRevertTauDays)
            val dH = dTarget + (dEdge - dTarget) * decay
            curPhase = normalizeCircularHour(curPhase + dH)
            states[observedDays - 1 + h] = CircularSsmDayState(
                dayNumber = dataEndDay + h,
                phase = curPhase,
                drift = dH,
                concentration = max(0.1, 0.5 * exp(-0.1 * h)),
                isForecast = true,
            )
        }
    }

    return states.map { checkNotNull(it) }
}

private fun normalizeOrReset(dist: DoubleArray, sum: Double, grid: CircularSsmGrid) {
    if (sum > 0.0 && sum.isFinite()) {
        val inv = 1.0 / sum
        for (i in dist.indices) dist[i] *= inv
    } else {
        val uniformPhase = 1.0 / grid.phaseCount
        for (k in 0 until grid.driftCount) {
            val base = k * grid.phaseCount
            val v = grid.driftPrior[k] * uniformPhase
            for (m in 0 until grid.phaseCount) dist[base + m] = v
        }
    }
}

private fun medianOfRange(values: DoubleArray, startInclusive: Int, endExclusive: Int): Double {
    val count = endExclusive - startInclusive
    if (count <= 0) return 0.0
    val slice = values.copyOfRange(startInclusive, endExclusive)
    slice.sort()
    val mid = count / 2
    return if (count % 2 == 0) (slice[mid - 1] + slice[mid]) * 0.5 else slice[mid]
}

private class CircularSsmGrid(private val config: CircularSsmConfig) {
    val phaseCount: Int = config.phaseBins
    val dPhi: Double = 24.0 / phaseCount
    val phases: DoubleArray = DoubleArray(phaseCount) { it * dPhi }
    val cosPhase: DoubleArray = DoubleArray(phaseCount) { cos(2.0 * PI * phases[it] / 24.0) }
    val sinPhase: DoubleArray = DoubleArray(phaseCount) { sin(2.0 * PI * phases[it] / 24.0) }

    val drifts: DoubleArray = buildDriftGrid(config.driftMin, config.driftMax, config.driftStep)
    val driftCount: Int = drifts.size
    val driftPrior: DoubleArray = buildDriftPrior(drifts)

    private val kernelSize: Int
    private val kernelShifts: Array<IntArray>
    private val kernelWeights: Array<DoubleArray>
    private val margPhaseScratch = DoubleArray(phaseCount)

    init {
        val halfW = max(3, ceil(3.5 * config.phaseSigmaHours / dPhi).toInt())
        kernelSize = 2 * halfW + 1
        kernelShifts = Array(driftCount) { IntArray(kernelSize) }
        kernelWeights = Array(driftCount) { DoubleArray(kernelSize) }
        for (k in 0 until driftCount) {
            val exactBins = drifts[k] / dPhi
            val baseShift = exactBins.roundToInt()
            var wSum = 0.0
            for (oi in 0 until kernelSize) {
                val off = oi - halfW
                val totalShift = ((baseShift + off) % phaseCount + phaseCount) % phaseCount
                kernelShifts[k][oi] = totalShift
                val errHours = (off - (exactBins - baseShift)) * dPhi
                val w = exp(-0.5 * (errHours / config.phaseSigmaHours) * (errHours / config.phaseSigmaHours))
                kernelWeights[k][oi] = w
                wSum += w
            }
            val invW = 1.0 / wSum
            for (oi in 0 until kernelSize) kernelWeights[k][oi] *= invW
        }
    }

    fun observationLikelihood(anchors: List<CircularSsmAnchor>): DoubleArray {
        val lik = DoubleArray(phaseCount) { 1.0 }
        val oneGauss = DoubleArray(phaseCount)
        val inlierWeight = 1.0 - config.outlierProb
        val outlierDensity = config.outlierProb / 24.0

        for (anchor in anchors) {
            val sigma = config.obsSigmaHours / sqrt(max(anchor.weight, 0.05))
            val invTwoVar = 0.5 / (sigma * sigma)
            var gSum = 0.0
            for (m in 0 until phaseCount) {
                var diff = phases[m] - anchor.clockHour
                if (diff > 12.0) diff -= 24.0
                if (diff < -12.0) diff += 24.0
                val g = exp(-diff * diff * invTwoVar)
                oneGauss[m] = g
                gSum += g
            }
            val norm = gSum * dPhi
            if (norm > 0.0) {
                val invNorm = inlierWeight / norm
                for (m in 0 until phaseCount) {
                    lik[m] *= oneGauss[m] * invNorm + outlierDensity
                }
            }
        }
        var maxVal = 0.0
        for (m in 0 until phaseCount) if (lik[m] > maxVal) maxVal = lik[m]
        if (maxVal > 0.0) {
            val invMax = 1.0 / maxVal
            for (m in 0 until phaseCount) lik[m] *= invMax
        }
        return lik
    }

    fun driftStepForward(input: DoubleArray, output: DoubleArray) {
        val pd = config.driftDiffusionProb
        val pj = config.regimeJumpProb
        val stayLocal = 1.0 - pj
        val keepEdge = 1.0 - pd
        val keepMid = 1.0 - 2.0 * pd

        margPhaseScratch.fill(0.0)
        for (k in 0 until driftCount) {
            val base = k * phaseCount
            for (m in 0 until phaseCount) {
                margPhaseScratch[m] += input[base + m]
            }
        }

        for (k in 0 until driftCount) {
            val outBase = k * phaseCount
            val jumpScale = pj * driftPrior[k]
            when (k) {
                0 -> {
                    val nextBase = phaseCount
                    for (m in 0 until phaseCount) {
                        val local = keepEdge * input[m] + pd * input[nextBase + m]
                        output[m] = stayLocal * local + jumpScale * margPhaseScratch[m]
                    }
                }
                driftCount - 1 -> {
                    val prevBase = (k - 1) * phaseCount
                    for (m in 0 until phaseCount) {
                        val local = pd * input[prevBase + m] + keepEdge * input[outBase + m]
                        output[outBase + m] = stayLocal * local + jumpScale * margPhaseScratch[m]
                    }
                }
                else -> {
                    val prevBase = (k - 1) * phaseCount
                    val nextBase = (k + 1) * phaseCount
                    for (m in 0 until phaseCount) {
                        val local = pd * input[prevBase + m] + keepMid * input[outBase + m] + pd * input[nextBase + m]
                        output[outBase + m] = stayLocal * local + jumpScale * margPhaseScratch[m]
                    }
                }
            }
        }
    }

    fun driftStepBackward(input: DoubleArray, output: DoubleArray) {
        val pd = config.driftDiffusionProb
        val pj = config.regimeJumpProb
        val stayLocal = 1.0 - pj
        val keepEdge = 1.0 - pd
        val keepMid = 1.0 - 2.0 * pd

        margPhaseScratch.fill(0.0)
        for (k in 0 until driftCount) {
            val base = k * phaseCount
            val priorW = driftPrior[k]
            for (m in 0 until phaseCount) {
                margPhaseScratch[m] += priorW * input[base + m]
            }
        }

        for (k in 0 until driftCount) {
            val outBase = k * phaseCount
            when (k) {
                0 -> {
                    val nextBase = phaseCount
                    for (m in 0 until phaseCount) {
                        val local = keepEdge * input[m] + pd * input[nextBase + m]
                        output[m] = stayLocal * local + pj * margPhaseScratch[m]
                    }
                }
                driftCount - 1 -> {
                    val prevBase = (k - 1) * phaseCount
                    for (m in 0 until phaseCount) {
                        val local = pd * input[prevBase + m] + keepEdge * input[outBase + m]
                        output[outBase + m] = stayLocal * local + pj * margPhaseScratch[m]
                    }
                }
                else -> {
                    val prevBase = (k - 1) * phaseCount
                    val nextBase = (k + 1) * phaseCount
                    for (m in 0 until phaseCount) {
                        val local = pd * input[prevBase + m] + keepMid * input[outBase + m] + pd * input[nextBase + m]
                        output[outBase + m] = stayLocal * local + pj * margPhaseScratch[m]
                    }
                }
            }
        }
    }

    fun phaseStepForward(input: DoubleArray, output: DoubleArray) {
        output.fill(0.0)
        for (k in 0 until driftCount) {
            val base = k * phaseCount
            val shifts = kernelShifts[k]
            val weights = kernelWeights[k]
            for (oi in 0 until kernelSize) {
                val shift = shifts[oi]
                val w = weights[oi]
                var dst = shift
                for (m in 0 until phaseCount) {
                    output[base + dst] += w * input[base + m]
                    dst++
                    if (dst == phaseCount) dst = 0
                }
            }
        }
    }

    fun phaseStepBackward(input: DoubleArray, output: DoubleArray) {
        output.fill(0.0)
        for (k in 0 until driftCount) {
            val base = k * phaseCount
            val shifts = kernelShifts[k]
            val weights = kernelWeights[k]
            for (oi in 0 until kernelSize) {
                val shift = shifts[oi]
                val w = weights[oi]
                var src = shift
                for (m in 0 until phaseCount) {
                    output[base + m] += w * input[base + src]
                    src++
                    if (src == phaseCount) src = 0
                }
            }
        }
    }

    fun expectedDrift(dist: DoubleArray): Double {
        var mean = 0.0
        for (k in 0 until driftCount) {
            val base = k * phaseCount
            var kSum = 0.0
            for (m in 0 until phaseCount) kSum += dist[base + m]
            mean += kSum * drifts[k]
        }
        return mean
    }

    private companion object {
        fun buildDriftGrid(minVal: Double, maxVal: Double, step: Double): DoubleArray {
            val count = ((maxVal - minVal) / step).roundToInt() + 1
            return DoubleArray(count) { idx ->
                val raw = minVal + idx * step
                (raw * 10_000.0).roundToInt() / 10_000.0
            }
        }

        fun buildDriftPrior(drifts: DoubleArray): DoubleArray {
            val n = drifts.size
            val ent = DoubleArray(n) { k -> exp(-0.5 * (drifts[k] / 0.18) * (drifts[k] / 0.18)) }
            val n24 = DoubleArray(n) { k -> exp(-0.5 * ((drifts[k] - 0.75) / 0.55) * ((drifts[k] - 0.75) / 0.55)) }
            val sweep = DoubleArray(n) { k ->
                val d = drifts[k]
                if (d >= 0.0) {
                    exp(-0.5 * ((d - 1.6) / 0.8) * ((d - 1.6) / 0.8))
                } else {
                    0.15 * exp(-0.5 * ((d + 0.4) / 0.6) * ((d + 0.4) / 0.6))
                }
            }
            normalizeInPlace(ent)
            normalizeInPlace(n24)
            normalizeInPlace(sweep)
            val pi = DoubleArray(n) { k ->
                max(1e-4, 0.14 * ent[k] + 0.70 * n24[k] + 0.16 * sweep[k])
            }
            normalizeInPlace(pi)
            return pi
        }

        fun normalizeInPlace(a: DoubleArray) {
            var s = 0.0
            for (v in a) s += v
            if (s > 0.0) {
                val inv = 1.0 / s
                for (i in a.indices) a[i] *= inv
            }
        }
    }
}

private const val ENTRAINED_DRIFT_THRESHOLD = 0.25
private const val FORECAST_HISTORY_LOOKBACK_DAYS = 90
