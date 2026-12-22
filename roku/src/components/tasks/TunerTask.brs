' Names the function the task runs
sub Init()
    m.top.functionName = "RunTuner"
end sub

' Listens until the button is let go
sub RunTuner()
    microphone = CreateObject("roMicrophone")
    if microphone <> invalid
        port = CreateObject("roMessagePort")
        microphone.SetMessagePort(port)
        microphone.SetPrompt("Pluck one string while holding OK")
        if microphone.CanRecord() and microphone.StartRecording()
            m.top.opened = true
            Listen(port)
        end if
    end if
    m.top.done = true
end sub

' Finds the pitch of what arrives. The samples are thinned out to about 4000 a second, enough for the notes of a tuning, as
' this language is slow.
sub Listen(port as object)
    samples = []
    while true
        message = Wait(5000, port)
        if message = invalid then return
        if Type(message) = "roMicrophoneEvent"
            if message.IsRecordingDone() then return
            if message.IsRecordingInfo()
                info = message.GetInfo()
                factor = info.sample_rate \ 4000
                if factor < 1 then factor = 1
                AddSamples(samples, info.sample_data, factor)
                ' a fifth of a second, enough for two periods of the lowest strings; anything older is over
                if samples.Count() >= 800
                    latest = []
                    for i = samples.Count() - 800 to samples.Count() - 1
                        latest.Push(samples[i])
                    end for
                    samples = []
                    m.top.heard = { pitch: FindPitch(latest, info.sample_rate / factor) }
                end if
            end if
        end if
    end while
end sub
