# مدارآزما (MadarAzma)

طراحی و شبیه‌سازی مدارهای برق صنعتی.

© 2026 Davood Najafabadi — All rights reserved. این پروژه متن‌باز نیست؛ کد و منابع آن اختصاصی است (فایل LICENSE).
راهنمای انتشار در کافه‌بازار: پوشه `store/` (فایل PUBLISHING_FA.md).

## Persian teacher voice update (v4)

- Added a speech-only Persian pronunciation lexicon and short-vowel marks (fatḥa, kasra, ḍamma, shadda) for common teacher vocabulary and electrical terms. The displayed lesson text remains unchanged.
- Explicitly corrected examples such as `کُنتاکتُر` and `دُرُست`.
- Reduced automatic teacher quiet/settle delays and increased neural synthesis playback speed for older installs that still have the former 0.9 rate saved.
- Increased the ONNX inference thread count to 3–4 CPU threads where available.

Note: Persian short vowels are context-dependent. This offline lexicon/rule pass substantially improves the known teacher vocabulary, but it is not a full general-purpose Persian diacritizer; unseen names or ambiguous words may still need entries.
