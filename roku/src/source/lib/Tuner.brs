' The tuner: notes, tunings and finding a sound's pitch, as web/src/model/tuner.ts and pitch.ts and the app's data/tuner do.
' Notes are MIDI numbers: 69 is A4, and 60 middle C.

' The instruments the tuner knows, each {id, label, pro, tunings: [{id, name, strings, pro}]}, strings being each string's note
' in the order they're shown. pro says it needs Tabs Lite Pro.
function TunerInstruments() as object
    return [
        {
            id: "Guitar", label: "Guitar", pro: false, tunings: [
                { id: "guitar_standard", name: "Standard", strings: [40, 45, 50, 55, 59, 64], pro: false },
                { id: "guitar_drop_d", name: "Drop D", strings: [38, 45, 50, 55, 59, 64], pro: false },
                { id: "guitar_half_step_down", name: "Half step down", strings: [39, 44, 49, 54, 58, 63], pro: true },
                { id: "guitar_full_step_down", name: "Full step down", strings: [38, 43, 48, 53, 57, 62], pro: true },
                { id: "guitar_drop_c", name: "Drop C", strings: [36, 43, 48, 53, 57, 62], pro: true },
                { id: "guitar_dadgad", name: "DADGAD", strings: [38, 45, 50, 55, 57, 62], pro: true },
                { id: "guitar_open_g", name: "Open G", strings: [38, 43, 50, 55, 59, 62], pro: true },
                { id: "guitar_open_d", name: "Open D", strings: [38, 45, 50, 54, 57, 62], pro: true },
                { id: "guitar_open_e", name: "Open E", strings: [40, 47, 52, 56, 59, 64], pro: true }
            ]
        },
        {
            id: "BaritoneGuitar", label: "Baritone guitar", pro: true, tunings: [
                { id: "baritone_b_standard", name: "B Standard", strings: [35, 40, 45, 50, 54, 59], pro: true },
                { id: "baritone_a_standard", name: "A Standard", strings: [33, 38, 43, 48, 52, 57], pro: true },
                { id: "baritone_c_standard", name: "C Standard", strings: [36, 41, 46, 51, 55, 60], pro: true }
            ]
        },
        {
            id: "Guitar12", label: "12-string guitar", pro: false, tunings: [
                { id: "guitar12_standard", name: "Standard", strings: [40, 52, 45, 57, 50, 62, 55, 67, 59, 59, 64, 64], pro: false },
                { id: "guitar12_drop_d", name: "Drop D", strings: [38, 50, 45, 57, 50, 62, 55, 67, 59, 59, 64, 64], pro: false }
            ]
        },
        {
            id: "Guitar7", label: "7-string guitar", pro: true, tunings: [
                { id: "guitar7_standard", name: "Standard", strings: [35, 40, 45, 50, 55, 59, 64], pro: true },
                { id: "guitar7_drop_a", name: "Drop A", strings: [33, 40, 45, 50, 55, 59, 64], pro: true }
            ]
        },
        {
            id: "Bass", label: "Bass", pro: false, tunings: [
                { id: "bass_standard", name: "Standard", strings: [28, 33, 38, 43], pro: false },
                { id: "bass_drop_d", name: "Drop D", strings: [26, 33, 38, 43], pro: false },
                { id: "bass_half_step_down", name: "Half step down", strings: [27, 32, 37, 42], pro: true },
                { id: "bass_drop_c", name: "Drop C", strings: [24, 31, 36, 41], pro: true }
            ]
        },
        {
            id: "Bass5", label: "5-string bass", pro: false, tunings: [
                { id: "bass5_standard", name: "Standard", strings: [23, 28, 33, 38, 43], pro: false }
            ]
        },
        {
            id: "Ukulele", label: "Ukulele", pro: false, tunings: [
                { id: "ukulele_standard", name: "Standard", strings: [67, 60, 64, 69], pro: false },
                { id: "ukulele_low_g", name: "Low G", strings: [55, 60, 64, 69], pro: true },
                { id: "ukulele_baritone", name: "Baritone", strings: [50, 55, 59, 64], pro: true }
            ]
        },
        {
            id: "Banjo", label: "Banjo", pro: false, tunings: [
                { id: "banjo_open_g", name: "Open G", strings: [67, 50, 55, 59, 62], pro: false },
                { id: "banjo_double_c", name: "Double C", strings: [67, 48, 55, 60, 62], pro: true }
            ]
        },
        {
            id: "TenorBanjo", label: "Tenor banjo", pro: false, tunings: [
                { id: "tenor_banjo_standard", name: "Standard", strings: [48, 55, 62, 69], pro: false }
            ]
        },
        {
            id: "Mandolin", label: "Mandolin", pro: true, tunings: [
                { id: "mandolin_standard", name: "Standard", strings: [55, 62, 69, 76], pro: true }
            ]
        },
        {
            id: "Violin", label: "Violin", pro: true, tunings: [
                { id: "violin_standard", name: "Standard", strings: [55, 62, 69, 76], pro: true }
            ]
        },
        {
            id: "Viola", label: "Viola", pro: true, tunings: [
                { id: "viola_standard", name: "Standard", strings: [48, 55, 62, 69], pro: true }
            ]
        },
        {
            id: "Cello", label: "Cello", pro: true, tunings: [
                { id: "cello_standard", name: "Standard", strings: [36, 43, 50, 57], pro: true }
            ]
        }
    ]
end function

' The instrument and tuning with a tuning's ID, {instrument, tuning}; the instrument's free standard tuning, or a guitar's, if
' pro is false and it needs Tabs Lite Pro, or a guitar's if there's none with that ID
function TunerChoice(tuningId as string, pro as boolean) as object
    known = TunerInstruments()
    for each instrument in known
        for each tuning in instrument.tunings
            if tuning.id = tuningId
                if pro or not (instrument.pro or tuning.pro) then return { instrument: instrument, tuning: tuning }
                if not instrument.pro then return { instrument: instrument, tuning: instrument.tunings[0] }
            end if
        end for
    end for
    return { instrument: known[0], tuning: known[0].tunings[0] }
end function

' The note a frequency is, with a fraction for how far it's off, when A4 is a4Hz
function MidiFromHz(hz as float, a4Hz as float) as float
    return 69 + 12 * Log(hz / a4Hz) / Log(2)
end function

' A note's name with its octave, as in E2
function NoteWithOctave(midi as integer, useFlats as boolean, notation as string) as string
    return DisplayChord(TransposeChord("C", PositiveMod(midi, 12), useFlats), notation) + (midi \ 12 - 1).ToStr()
end function

' The pitch of a stretch of sound, as {hz, clarity}, clarity being 1 for a pure tone and near 0 for noise; invalid for silence or
' no clear pitch. samples go from -1 to 1. It's the McLeod method: the shift at which the sound best matches itself is its period.
function FindPitch(samples as object, sampleRate as float, minHz = 25 as float, maxHz = 1000 as float) as object
    count = samples.Count()
    total = 0.0
    for each sample in samples
        total = total + sample
    end for
    mean = total / count
    power = 0.0
    centered = []
    for each sample in samples
        value = sample - mean
        centered.Push(value)
        power = power + value * value
    end for
    ' about -54 dB: a string that has died away
    if Sqr(power / count) < 0.002 then return invalid

    longest = Int(sampleRate / minHz)
    if longest > count \ 2 then longest = count \ 2
    matches = [1.0]
    for shift = 1 to longest
        matches.Push(MatchAt(centered, shift))
    end for

    ' the best match in each stretch above 0, after the first, which is only the sound matching itself unshifted
    shift = 1
    while shift < longest and matches[shift] > 0
        shift = shift + 1
    end while
    peaks = []
    best = -1
    while shift < longest
        if matches[shift] > 0
            if best < 0 or matches[shift] > matches[best] then best = shift
        else if best >= 0
            peaks.Push(best)
            best = -1
        end if
        shift = shift + 1
    end while
    if best >= 0 then peaks.Push(best)
    highest = 0.0
    for each peak in peaks
        if matches[peak] > highest then highest = matches[peak]
    end for
    period = -1
    for each peak in peaks
        ' the first nearly as good as the best, or a string would often read an octave low
        if period < 0 and matches[peak] >= 0.9 * highest and peak >= sampleRate / maxHz then period = peak
    end for
    if period < 0 then return invalid

    refined = PeakNear(matches, period)
    ' over several periods the same error in samples is a smaller one in pitch, which high notes need at this sample rate
    periods = 2
    while (periods + 0.5) * refined < longest
        candidate = Int(periods * refined + 0.5)
        if candidate + 1 <= longest and matches[candidate] > 0.8 * highest then refined = PeakNear(matches, candidate) / periods
        periods = periods + 1
    end while
    return { hz: sampleRate / refined, clarity: matches[period] }
end function

' How well sound matches itself shifted by some samples: 1 exactly, 0 not at all, and below 0 the opposite
function MatchAt(samples as object, shift as integer) as float
    product = 0.0
    power = 0.0
    for i = 0 to samples.Count() - 1 - shift
        a = samples[i]
        b = samples[i + shift]
        product = product + a * b
        power = power + a * a + b * b
    end for
    if power <= 0 then return 0
    return 2 * product / power
end function

' Where the top of a peak at or beside index is, between the samples
function PeakNear(values as object, index as integer) as float
    top = index
    if index > 1 and values[index - 1] > values[top] then top = index - 1
    if index < values.Count() - 1 and values[index + 1] > values[top] then top = index + 1
    if top < 1 or top >= values.Count() - 1 then return top
    curve = values[top - 1] - 2 * values[top] + values[top + 1]
    if curve = 0 then return top
    return top + 0.5 * (values[top - 1] - values[top + 1]) / curve
end function

' A steady reading out of the last few pitches: {target, cents, string, inTune}, or invalid without a clear one. tracker is {} to
' start with and remembers what it needs; strings is empty to tune to any note, and string is then -1.
function TrackPitch(tracker as object, pitch as object, strings as object, a4Hz as float) as object
    if pitch = invalid or pitch.clarity < 0.85 then return invalid
    if tracker.recent = invalid then tracker.recent = []
    tracker.recent.Push(MidiFromHz(pitch.hz, a4Hz))
    if tracker.recent.Count() > 5 then tracker.recent.Shift()
    sorted = []
    sorted.Append(tracker.recent)
    sorted.Sort()
    ' the middle one, so a single wrong octave doesn't show
    midi = sorted[sorted.Count() \ 2]

    nearest = -1
    target = Int(midi + 0.5)
    for i = 0 to strings.Count() - 1
        if nearest < 0 or Abs(midi - strings[i]) < Abs(midi - strings[nearest]) then nearest = i
    end for
    if nearest >= 0 then target = strings[nearest]
    cents = (midi - target) * 100
    if tracker.target = target
        cents = tracker.cents + 0.5 * (cents - tracker.cents)
    else
        tracker.steady = 0
    end if
    tracker.target = target
    tracker.cents = cents
    if Abs(cents) <= 4
        tracker.steady = tracker.steady + 1
    else
        tracker.steady = 0
    end if
    return { target: target, cents: cents, string: nearest, inTune: tracker.steady >= 2 }
end function

' Every `factor` samples of 16-bit sound (bytes, the low one first) as their average from -1 to 1, added to samples
sub AddSamples(samples as object, bytes as object, factor as integer)
    for i = 0 to bytes.Count() - 2 * factor step 2 * factor
        total = 0
        for j = 0 to factor - 1
            value = bytes[i + 2 * j] + 256 * bytes[i + 2 * j + 1]
            if value > 32767 then value = value - 65536
            total = total + value
        end for
        samples.Push(total / (factor * 32768))
    end for
end sub
