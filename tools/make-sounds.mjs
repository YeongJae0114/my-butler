// Generates the two built-in sounds, so the app ships no third-party audio. Run: node tools/make-sounds.mjs
import { writeFileSync } from "node:fs";

const RATE = 22050;

function save(name, seconds, sampleAt) {
  const count = Math.round(RATE * seconds);
  const wav = Buffer.alloc(44 + count * 2);
  wav.write("RIFF", 0); wav.writeUInt32LE(36 + count * 2, 4); wav.write("WAVEfmt ", 8);
  wav.writeUInt32LE(16, 16); wav.writeUInt16LE(1, 20); wav.writeUInt16LE(1, 22);
  wav.writeUInt32LE(RATE, 24); wav.writeUInt32LE(RATE * 2, 28); wav.writeUInt16LE(2, 32); wav.writeUInt16LE(16, 34);
  wav.write("data", 36); wav.writeUInt32LE(count * 2, 40);
  for (let i = 0; i < count; i++) {
    const value = Math.max(-1, Math.min(1, sampleAt(i / RATE)));
    wav.writeInt16LE(Math.round(value * 32767), 44 + i * 2);
  }
  writeFileSync(new URL(`../app/src/main/res/raw/${name}.wav`, import.meta.url), wav);
}

/** A struck bell: a sharp start, then overtones that die away faster than the base note. */
function bell(t, frequency, decay) {
  if (t < 0) return 0;
  return Math.min(1, t * 200) * (
    Math.sin(2 * Math.PI * frequency * t) * Math.exp(-t * decay) +
    0.5 * Math.sin(2 * Math.PI * frequency * 2.76 * t) * Math.exp(-t * decay * 2.2) +
    0.25 * Math.sin(2 * Math.PI * frequency * 5.4 * t) * Math.exp(-t * decay * 4)
  );
}

// Three rising bells.
save("chime", 4, (t) => 0.42 * (bell(t, 523.25, 1.4) + bell(t - 0.6, 659.25, 1.4) + bell(t - 1.2, 783.99, 1.2)) * Math.min(1, (4 - t) * 4));
// Four quick, piercing strikes and a pause, looped.
save("alarm", 1.6, (t) => 0.6 * [0, 0.2, 0.4, 0.6].reduce((sum, start) => sum + bell(t - start, 1046.5, 9), 0));
