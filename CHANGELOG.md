# Changelog

## [1.1.0](https://github.com/EliaxZen/cofre/compare/v1.0.0...v1.1.0) (2026-12-19)


### Features

* **autofill:** pt-BR and en field detection heuristics ([72ae52e](https://github.com/EliaxZen/cofre/commit/72ae52eea94cd5b56311ddf093633caf2c24aea1))
* **autofill:** pt-BR and en field detection heuristics ([ffc6d82](https://github.com/EliaxZen/cofre/commit/ffc6d829805e532be151365c75d91580d74a7fbf))
* **autofill:** public suffix list, host normalization and site matcher ([f667c64](https://github.com/EliaxZen/cofre/commit/f667c649335f5c61ec569c4322361474c698c73a))
* **autofill:** public suffix list, host normalization and site matcher ([2376a2f](https://github.com/EliaxZen/cofre/commit/2376a2f2a664154ce9c5f8a617a43acb9eb4b54a))
* **autofill:** requester identity policy and item matcher ([99233b1](https://github.com/EliaxZen/cofre/commit/99233b17dfba80ee64523c30c272eae9148269a8))
* **autofill:** requester identity policy and item matcher ([6d607ac](https://github.com/EliaxZen/cofre/commit/6d607ace8de1ee408568c18b1c40c0a62fa1a2c7))
* **ui:** add favorites section to the item list ([7ee4a70](https://github.com/EliaxZen/cofre/commit/7ee4a708df5e59dbc4d85bf953a1574a32e0d29d))
* **vault:** v2 item links in vault body, lazy migration ([46bef8e](https://github.com/EliaxZen/cofre/commit/46bef8eded71860f350d6df58e24cef36a3d5578))
* **vault:** v2 item links in vault body, lazy migration ([c3f618d](https://github.com/EliaxZen/cofre/commit/c3f618d67455b0279b5ff71a179efa712963067d))


### Bug Fixes

* **autofill:** apply word rules over password inputType and harden username fallback ([be299e7](https://github.com/EliaxZen/cofre/commit/be299e761e50ece7901da457e8d6a470a159966a))
* **autofill:** exec bit on psl scripts, skip IDN for ascii psl rules ([9216a70](https://github.com/EliaxZen/cofre/commit/9216a70b0b8aee22f7ec02f59135a810e9bf7ba3))
* **autofill:** trustworthy registrable-domain check for weak matches ([57e2886](https://github.com/EliaxZen/cofre/commit/57e2886f4efbcd55cd92a292926d7fff292d99a5))
* **security:** count text edits as interaction for inactivity lock ([e517162](https://github.com/EliaxZen/cofre/commit/e51716227246a61f043dd93f52080095bdeb8be1))
* **security:** keep biometrics on transient IO errors and recreate key after invalidation ([785657d](https://github.com/EliaxZen/cofre/commit/785657dd3645593414f7365880c57b35af6480c8))
* **security:** keep biometrics on transient IO errors and recreate key after invalidation ([fbf276a](https://github.com/EliaxZen/cofre/commit/fbf276a2e08ad840108f6376782ea2235ae405bf))
* **security:** lock on process stop even when MainActivity never started ([0eaac4d](https://github.com/EliaxZen/cofre/commit/0eaac4dedb1ebc231b2e64871891e50b3f8ed800))
* **security:** lock on process stop even when MainActivity never started ([ce55f8c](https://github.com/EliaxZen/cofre/commit/ce55f8caedc29032f56a6492084ef52a09c94953))
* **security:** renotify on missing bio.bin, rethrow cancellation, require onInvalidated ([bba497e](https://github.com/EliaxZen/cofre/commit/bba497e87c0f9745fa05d18b74b048fa956c59e1))
* **ui:** align Setup file picker guards with Settings ([a547154](https://github.com/EliaxZen/cofre/commit/a54715461f4e0ebac690352fb96bbe6138942323))
* **ui:** clear whole back stack on lock/unlock navigation ([9b63b8c](https://github.com/EliaxZen/cofre/commit/9b63b8c4fe8010e7e478555e28d761b38d254012))
* **ui:** delete the empty document when backup export fails ([6d09df6](https://github.com/EliaxZen/cofre/commit/6d09df657ec1f8dbafaedcfd752a8f9a19966fef))
* **ui:** handle configuration changes in MainActivity without recreation ([2b6b01c](https://github.com/EliaxZen/cofre/commit/2b6b01c8690e2d9ed4099b3208304f837fb63d2e))
* **ui:** scope export cleanup to the write step; extend MainActivity configChanges ([0bf00fe](https://github.com/EliaxZen/cofre/commit/0bf00fe6943542ca045b17a0ed9c8f0e1cc27259))
* **ui:** v1 final review fixes (navigation, idle timer, export, rotation, favorites) ([9f351e4](https://github.com/EliaxZen/cofre/commit/9f351e4599da17ebe76c539dd5128d8fb3b32b67))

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
