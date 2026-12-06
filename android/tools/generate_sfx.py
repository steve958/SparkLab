"""Renders SparkLab's sound effects to WAV for the Android app.

The web app synthesizes these at runtime with Web Audio (app/src/lib/audio.ts).
This script reproduces each recipe sample by sample (same frequencies,
waveforms, gains, exponential decays and the 0.3 master gain) so both apps
sound the same. The web's reduced-motion mode scales every sound by 0.3;
Android applies that as SoundPool playback volume, so one file per sound.

Re-run after changing audio.ts:
    python android/tools/generate_sfx.py
Writes core-ui/src/main/res/raw/sfx_*.wav (16-bit mono, 44.1 kHz).
Needs numpy.
"""
from pathlib import Path
import wave

import numpy as np

RATE = 44_100
MASTER = 0.3  # masterGain.gain.value
OUT = Path(__file__).resolve().parent.parent / "core-ui" / "src" / "main" / "res" / "raw"


def _t(duration):
    return np.arange(int(round(RATE * duration))) / RATE


def _envelope(t, gain, duration):
    """setValueAtTime(gain) then exponentialRampToValueAtTime(0.001, duration)."""
    return gain * (0.001 / gain) ** (t / duration)


def _wave(kind, phase):
    """phase in cycles. Sawtooth is band-limited like the Web Audio oscillator."""
    if kind == "sine":
        return np.sin(2 * np.pi * phase)
    if kind == "sawtooth":
        out = np.zeros_like(phase)
        k = 1
        # Harmonics up to Nyquist for the base frequency of the call.
        while k * _wave.base < RATE / 2:
            out += ((-1) ** (k + 1)) * np.sin(2 * np.pi * k * phase) / k
            k += 1
        return out * (2 / np.pi)
    raise ValueError(kind)


def tone(freq, duration, kind="sine", volume=1.0):
    t = _t(duration)
    _wave.base = freq
    return _wave(kind, freq * t) * _envelope(t, volume, duration)


def sweep(f0, f1, duration, kind="sine", volume=1.0):
    t = _t(duration)
    # exponentialRampToValueAtTime on frequency; integrate for phase.
    freq = f0 * (f1 / f0) ** (t / duration)
    phase = np.cumsum(freq) / RATE
    _wave.base = max(f0, f1)
    return _wave(kind, phase) * _envelope(t, volume, duration)


def noise(duration, volume=1.0, seed=7):
    t = _t(duration)
    rng = np.random.default_rng(seed)  # fixed seed: reproducible file
    return (rng.random(len(t)) * 2 - 1) * _envelope(t, volume, duration)


def mix(*parts):
    """parts: (start_seconds, samples)."""
    length = max(int(round(start * RATE)) + len(s) for start, s in parts)
    out = np.zeros(length)
    for start, s in parts:
        i = int(round(start * RATE))
        out[i:i + len(s)] += s
    return out


SOUNDS = {
    "atom_spawn": lambda: tone(800, 0.05, "sine", 0.4),
    "bond_form": lambda: mix((0.0, tone(600, 0.1, "sine", 0.5)), (0.05, tone(1200, 0.1, "sine", 0.5 * 0.7))),
    "bond_ionic": lambda: sweep(400, 800, 0.15, "sine", 0.5),
    "invalid_action": lambda: tone(200, 0.08, "sawtooth", 0.15),
    "mission_complete": lambda: mix(*[(i * 0.12, tone(f, 0.4, "sine", 0.5 * 0.6)) for i, f in enumerate([261.63, 329.63, 392.0, 523.25])]),
    "star_award": lambda: tone(2000, 0.08, "sine", 0.3),
    "ui_click": lambda: noise(0.01, 0.15),
}


def write(name, samples):
    pcm = np.clip(samples * MASTER, -1, 1)
    data = (pcm * 32767).astype("<i2").tobytes()
    path = OUT / f"sfx_{name}.wav"
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(RATE)
        w.writeframes(data)
    return path, len(samples) / RATE, float(np.abs(pcm).max())


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for name, render in SOUNDS.items():
        path, seconds, peak = write(name, render())
        print(f"{path.name:28s} {seconds * 1000:6.0f} ms  peak {peak:.3f}")
