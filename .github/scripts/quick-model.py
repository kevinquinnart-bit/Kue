# v2026.12.29
"""quick-model.py FOLDER ENCODER: writes to ENCODER the encoder of the words model in FOLDER, quicker to get ready.

What never changes in it is worked out here, once, for one sound at a time, and the rest is kept in the form the
runtime in KueTV's engine opens as it stands. A TV does all of that again each time with the encoder as it comes, which
is most of the wait before the first words. Fails when the two don't hear the same.
"""
import glob
import os
import sys
import wave

os.environ["ONNXSIM_FIXED_POINT_ITERS"] = "1000"

import numpy
import onnx
import onnxruntime
import onnxsim
import sherpa_onnx


def of_one_sound(encoder):
    """The encoder with no more in it than it needs for one sound at a time."""
    model = onnx.load(encoder)
    shapes = {
        i.name: [1 if d.dim_param else d.dim_value for d in i.type.tensor_type.shape.dim] for i in model.graph.input
    }
    small, right = onnxsim.simplify(model, overwrite_input_shapes=shapes)
    if not right:
        sys.exit("the smaller encoder doesn't give the same as the whole one")
    if not small.metadata_props:
        small.metadata_props.extend(model.metadata_props)
    return small


def opened_as_it_stands(model, to):
    """Writes the model to a file after everything the runtime does to it that suits any device."""
    how = onnxruntime.SessionOptions()
    how.graph_optimization_level = onnxruntime.GraphOptimizationLevel.ORT_ENABLE_EXTENDED
    how.optimized_model_filepath = to
    how.add_session_config_entry("session.save_model_format", "ORT")
    onnxruntime.InferenceSession(model.SerializeToString(), how, providers=["CPUExecutionProvider"])


def heard(folder, encoder):
    """The words of the sounds that come with the model."""
    engine = sherpa_onnx.OnlineRecognizer.from_transducer(
        tokens=f"{folder}/tokens.txt",
        encoder=encoder,
        decoder=f"{folder}/decoder.onnx",
        joiner=f"{folder}/joiner.onnx",
        model_type="zipformer2",
        num_threads=1,
    )
    words = []
    for file in sorted(glob.glob(f"{folder}/test_wavs/*.wav")):
        with wave.open(file) as sound:
            rate = sound.getframerate()
            samples = numpy.frombuffer(sound.readframes(sound.getnframes()), numpy.int16) / numpy.float32(32768)
        stream = engine.create_stream()
        stream.accept_waveform(rate, samples)
        stream.accept_waveform(rate, numpy.zeros(rate, numpy.float32))
        while engine.is_ready(stream):
            engine.decode_stream(stream)
        words.append(engine.get_result(stream))
    return words


folder, quick = sys.argv[1:]
opened_as_it_stands(of_one_sound(f"{folder}/encoder.onnx"), quick)
before, now = heard(folder, f"{folder}/encoder.onnx"), heard(folder, quick)
print(now)
if not any(before) or now != before:
    sys.exit(f"heard before: {before}")
