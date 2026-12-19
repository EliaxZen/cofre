# Changelog

## [1.0.0](https://github.com/EliaxZen/cofre/compare/v0.1.0...v1.0.0) (2026-12-19)


### Features

* **crypto:** argon2id kdf and aes-gcm aead ([1431832](https://github.com/EliaxZen/cofre/commit/1431832c1690ede7131b21708ee36d2f927b70ec))
* **crypto:** vault file format ([ad491ce](https://github.com/EliaxZen/cofre/commit/ad491ce00af37f950fd145b512de7b13f9b60e09))
* password generator, strength meter, kdf calibration, lock policies ([5465a94](https://github.com/EliaxZen/cofre/commit/5465a94b54316a17821cdf8f031840fdcb4b3b8b))
* **security:** biometrics, auto-lock, clipboard and window hardening ([f731110](https://github.com/EliaxZen/cofre/commit/f731110b83d6750c2089bb9280403bbbd139ac3f))
* **ui:** oled design system ([a2571a1](https://github.com/EliaxZen/cofre/commit/a2571a1ec95b7bbd122a287951a434e8232dba48))
* **ui:** real backdrop blur and previews ([6886670](https://github.com/EliaxZen/cofre/commit/6886670b02dd0fe8f13e2ba8d88043bfcf5c166e))
* **ui:** setup and lock flows ([494d49f](https://github.com/EliaxZen/cofre/commit/494d49f3314f1c653660164161dbdff917527cce))
* **ui:** setup and lock flows ([3f0c781](https://github.com/EliaxZen/cofre/commit/3f0c78104a7c76313c0054e01dfec6d6b92727a6))
* **ui:** vault screens, generator and settings ([0b8e2ed](https://github.com/EliaxZen/cofre/commit/0b8e2ed341b569e198a3146997b4a296a9b44e31))
* **ui:** vault screens, generator and settings ([731e479](https://github.com/EliaxZen/cofre/commit/731e47962ca66d29b0b468dbe60ddc8d6992e31e))
* **vault:** repository, storage and backup ([36a5d2a](https://github.com/EliaxZen/cofre/commit/36a5d2af4917cd64f337a924474ada0786941289))


### Bug Fixes

* **build:** harden signing and version parsing ([1ce52e7](https://github.com/EliaxZen/cofre/commit/1ce52e7eceed462256b33a27163fe2783e755d61))
* close strength meter bypasses ([a4cdf47](https://github.com/EliaxZen/cofre/commit/a4cdf477c4b8543cf9b9085d2ee3f8ee8728dd9d))
* **crypto:** validate key and nonce sizes ([0b1a28d](https://github.com/EliaxZen/cofre/commit/0b1a28d401f4d84e78291f9a5c740baf471986be))
* **crypto:** validate params on write and test boundaries ([599c469](https://github.com/EliaxZen/cofre/commit/599c469954c9b0f2e4086dc971449ddb659538e2))
* harden strength meter and unlock policy ([f2c5763](https://github.com/EliaxZen/cofre/commit/f2c5763d2e87fa6ce3eaba3d8afbad53ffa02020))
* **perf:** give perf variants their own .perf package and guard the seed receiver ([7dd0e45](https://github.com/EliaxZen/cofre/commit/7dd0e45bdf33bfb38ccb96ae5ee44d76d14276f4))
* **security:** correções da revisão de segurança ([d862a05](https://github.com/EliaxZen/cofre/commit/d862a05b26c6dbb8399090acd3a79b43dbd228db))
* **security:** defer lock after suspendFor, harden biometric enable/unlock, add tests ([e10fc6c](https://github.com/EliaxZen/cofre/commit/e10fc6c38755247dd00b798f6a6626a461bdbd78))
* **security:** lock on elapsedRealtime ceiling and recheck 72h rule on biometric unlock ([57cfdf3](https://github.com/EliaxZen/cofre/commit/57cfdf392bbfb0d232f18f1310c5a358c92b7470))
* **security:** persist the clipboard clear deadline and back it with an inexact alarm ([a716b79](https://github.com/EliaxZen/cofre/commit/a716b795aba15f7e77e1b804c1f6a705bf8ea0a5))
* **security:** register the clipboard clear receiver and check the deadline on foreground ([9d20c28](https://github.com/EliaxZen/cofre/commit/9d20c28eefa3ec8801fd97df295387aa01e3c41a))
* **ui:** guarded back, auto-lock save result, multi-line notes, secure dialogs ([6706623](https://github.com/EliaxZen/cofre/commit/6706623609834dfe3c30d7cbaa3e472ba4522f10))
* **ui:** harden IME flags on every text field ([1121fe4](https://github.com/EliaxZen/cofre/commit/1121fe407f1c7dc49638462edd93f1a79df6df98))
* **ui:** suspendFor ceiling, cached autolock, damaged vault result, unlock guards ([7f06b38](https://github.com/EliaxZen/cofre/commit/7f06b38691b0b40c296076efab2c30e8da5f126e))
* **ui:** utf-8 copy and accessibility ([4585ae7](https://github.com/EliaxZen/cofre/commit/4585ae74c70dc6385704f381dfdc062db81b1f20))
* **vault:** fail closed on races and bad state ([b28a5b1](https://github.com/EliaxZen/cofre/commit/b28a5b16765bdf63fe5b15f01bd7901c0bf2d448))
* **vault:** serialize operations and snapshot keys ([c51699d](https://github.com/EliaxZen/cofre/commit/c51699de3436bfe83c276b82a273593ddf978191))


### Performance Improvements

* argon2kt, baseline profile e taxa de atualização ([3c5b644](https://github.com/EliaxZen/cofre/commit/3c5b6442db6de2ccfcc6c7c97bf4f3647a416883))
* baseline profile, refresh rate and kdf choice ([8a601d2](https://github.com/EliaxZen/cofre/commit/8a601d23101cd871d6f29384faff8a5edd269bf7))
* fix review round 1 (kdf zeroing, fail-closed load, calibration) ([33d014a](https://github.com/EliaxZen/cofre/commit/33d014aae28a685d2af42d3f768d5147c6a16ab1))


### Miscellaneous Chores

* release 1.0.0 ([2fbb892](https://github.com/EliaxZen/cofre/commit/2fbb8920fb21ce3914928da350a4c7e905fadcef))
