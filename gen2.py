import numpy as np, soundfile as sf, librosa, torch
import matplotlib; matplotlib.use("Agg"); import matplotlib.pyplot as plt
from voxcpm import VoxCPM
lines = ["صباح الخير يا بطل. يومك النهارده هادي ومنظم.",
 "أحسنت يا بطل! خلصت مهمة جديدة.",
 "وقت التمرين يا بطل. يلا نبدأ."]
m = VoxCPM.from_pretrained("Trelis/egyptian-arabic-tts-research", load_denoiser=False, optimize=False)
from transformers import pipeline
asr = pipeline("automatic-speech-recognition", model="openai/whisper-small", device=-1)
fig, ax = plt.subplots(3,1,figsize=(9,7))
for i,t in enumerate(lines):
    w = m.generate(text=t, cfg_value=2.0, inference_timesteps=10)
    w = np.asarray(w).squeeze(); sr = m.tts_model.sample_rate
    sf.write(f"out/v{i}.wav", w, sr)
    zcr = float((np.diff(np.sign(w))!=0).mean())
    f0,_,_ = librosa.pyin(w.astype("float32"), fmin=70, fmax=400, sr=sr)
    f0m = float(np.nanmedian(f0)) if np.isfinite(f0).any() else -1
    w16 = librosa.resample(w.astype("float32"), orig_sr=sr, target_sr=16000)
    txt = asr({"raw": w16, "sampling_rate": 16000}, generate_kwargs={"language":"arabic","task":"transcribe"})["text"]
    print(i, "dur", round(len(w)/sr,2), "zcr", round(zcr,3), "median_f0", round(f0m), "ASR:", txt, flush=True)
    ax[i].specgram(w, NFFT=1024, Fs=sr, noverlap=768, cmap="magma"); ax[i].set_ylim(0,8000)
plt.tight_layout(); plt.savefig("out/spec.png", dpi=70)
