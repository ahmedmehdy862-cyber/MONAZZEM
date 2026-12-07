import os, torch, soundfile as sf, numpy as np
import matplotlib; matplotlib.use("Agg")
import matplotlib.pyplot as plt
from kokoro import KModel
from kemetone import EgyptianG2P
os.makedirs("../out", exist_ok=True)
print("torch", torch.__version__)
model = KModel(repo_id="Rabe3/kemetone", config="config.json", model="kemetone.pth").eval()
voice = torch.load("voices/kemetone.pt", map_location="cpu")
g2p = EgyptianG2P()
lines = ["النَّهَارْدَه الْجَوّ حِلْو أَوِي",
 "صَبَاحِ الْخِيرْ يَا بَطَلْ. يُومَكْ النَّهَارْدَه هَادِي وِمْنَظَّمْ.",
 "أَحْسَنْتْ يَا بَطَلْ! خَلَّصْتْ مُهِمَّه جِدِيدَه.",
 "وَقْتِ التَّمْرِينْ يَا بَطَلْ. يَلَّا نِبْدَأْ."]
fig, ax = plt.subplots(len(lines), 1, figsize=(9, 9))
for i, t in enumerate(lines):
    ipa = g2p(t); torch.manual_seed(0)
    with torch.no_grad():
        a = model(ipa, voice[len(ipa)-1])
    a = (a.audio if hasattr(a, "audio") else a).numpy()
    sf.write(f"../out/kemetone-{i}.wav", a, 24000)
    print(i, round(len(a)/24000,2), "zcr", round(float((np.diff(np.sign(a)) != 0).mean()),3))
    ax[i].specgram(a, NFFT=512, Fs=24000, noverlap=384, cmap="magma"); ax[i].set_ylim(0, 8000)
plt.tight_layout(); plt.savefig("../out/spec.png", dpi=70)
