package com.suraj.groundly.query.controller;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.dto.TranscriptionConfigResponse;
import com.suraj.groundly.query.dto.TranscriptionResponse;
import com.suraj.groundly.query.transcription.TranscriptionService;
import org.springframework.http.MediaType;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/** Speaking a question: the UI sends a recording here when the browser cannot transcribe it. */
@RestController
@RequestMapping(ApiPaths.TRANSCRIPTIONS)
public class TranscriptionController {

    private static final String PART_AUDIO = "audio";
    private static final String PART_LANGUAGE = "language";

    private final TranscriptionService transcriptions;

    public TranscriptionController(TranscriptionService transcriptions) {
        this.transcriptions = transcriptions;
    }

    @GetMapping(ApiPaths.TRANSCRIPTION_CONFIG)
    public TranscriptionConfigResponse config() {
        return transcriptions.config();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Mono<TranscriptionResponse> transcribe(
            @RequestPart(PART_AUDIO) FilePart audio,
            @RequestPart(name = PART_LANGUAGE, required = false) String language) {
        return transcriptions.transcribe(audio, language);
    }
}
