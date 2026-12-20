# Changelog

## [2.0.0](https://github.com/EliaxZen/cofre/compare/v1.0.0...v2.0.0) (2026-12-20)


### Features

* **autofill:** auth flow, ephemeral lock policy and fingerprint format ([abe60bb](https://github.com/EliaxZen/cofre/commit/abe60bbc1e8387dea40b5a6db70393c49af63971))
* **autofill:** authentication activity with link, confirmation and cert-change flows ([cae5ec7](https://github.com/EliaxZen/cofre/commit/cae5ec7bbb250a82072c5d6169da49b092245c29))
* **autofill:** authentication activity with link, confirmation and cert-change flows ([9b0750a](https://github.com/EliaxZen/cofre/commit/9b0750a2c5d11990e92d4439917d582cb7000c51))
* **autofill:** autofill service with locked authentication response ([ce38751](https://github.com/EliaxZen/cofre/commit/ce387518acfa25f7c2b17bed4ee61283bd1a1b3d))
* **autofill:** autofill service with locked authentication response ([c3cadf6](https://github.com/EliaxZen/cofre/commit/c3cadf65d0b19d79ce2d430dbd776d0baa17166d))
* **autofill:** browser allowlist collected from the device ([d513758](https://github.com/EliaxZen/cofre/commit/d513758f782c215a6e5242603f93fb9dd036d224))
* **autofill:** browser allowlist collected from the device ([0929d6f](https://github.com/EliaxZen/cofre/commit/0929d6f8b6bc36d44d9deeb6c97d5c90973f4487))
* **autofill:** fill engine, cert digest and accessibility probe ([4ee3080](https://github.com/EliaxZen/cofre/commit/4ee3080cfb653a02f0dc4406dc4f485354bb3488))
* **autofill:** pt-BR and en field detection heuristics ([72ae52e](https://github.com/EliaxZen/cofre/commit/72ae52eea94cd5b56311ddf093633caf2c24aea1))
* **autofill:** pt-BR and en field detection heuristics ([ffc6d82](https://github.com/EliaxZen/cofre/commit/ffc6d829805e532be151365c75d91580d74a7fbf))
* **autofill:** public suffix list, host normalization and site matcher ([f667c64](https://github.com/EliaxZen/cofre/commit/f667c649335f5c61ec569c4322361474c698c73a))
* **autofill:** public suffix list, host normalization and site matcher ([2376a2f](https://github.com/EliaxZen/cofre/commit/2376a2f2a664154ce9c5f8a617a43acb9eb4b54a))
* **autofill:** requester identity policy and item matcher ([99233b1](https://github.com/EliaxZen/cofre/commit/99233b17dfba80ee64523c30c272eae9148269a8))
* **autofill:** requester identity policy and item matcher ([6d607ac](https://github.com/EliaxZen/cofre/commit/6d607ace8de1ee408568c18b1c40c0a62fa1a2c7))
* **autofill:** save flow with confirmation activity ([2c8e39f](https://github.com/EliaxZen/cofre/commit/2c8e39fff4864077abff573446546c247b761d4b))
* **autofill:** save flow with confirmation activity ([a0d4ac5](https://github.com/EliaxZen/cofre/commit/a0d4ac52f0d38b306c40006f6fb6f65b684a6e37))
* **ui:** add favorites section to the item list ([7ee4a70](https://github.com/EliaxZen/cofre/commit/7ee4a708df5e59dbc4d85bf953a1574a32e0d29d))
* **ui:** autofill settings, diagnostics and item link editor ([3b671a3](https://github.com/EliaxZen/cofre/commit/3b671a3cff5ed403624947bef11e06e2e38bd456))
* **ui:** autofill settings, diagnostics and item link editor ([ddc8ed1](https://github.com/EliaxZen/cofre/commit/ddc8ed189545b2a6970fd83787285b6836969d14))
* **vault:** v2 item links in vault body, lazy migration ([46bef8e](https://github.com/EliaxZen/cofre/commit/46bef8eded71860f350d6df58e24cef36a3d5578))
* **vault:** v2 item links in vault body, lazy migration ([c3f618d](https://github.com/EliaxZen/cofre/commit/c3f618d67455b0279b5ff71a179efa712963067d))


### Bug Fixes

* **autofill:** accumulate warnings, sanitize app label, recheck on deliver, fresh auth for new links, lock on stop ([c7da665](https://github.com/EliaxZen/cofre/commit/c7da665d661f57abc5542124c7f4f3411b06c0a2))
* **autofill:** allowlist records effective signer set, not source stamp ([bc5517f](https://github.com/EliaxZen/cofre/commit/bc5517f747ad29a7a7214d0b72e87e7dd320ea56))
* **autofill:** apply word rules over password inputType and harden username fallback ([be299e7](https://github.com/EliaxZen/cofre/commit/be299e761e50ece7901da457e8d6a470a159966a))
* **autofill:** auth activity takes identity from service session token, not the intent structure ([74f803b](https://github.com/EliaxZen/cofre/commit/74f803baa426fb420243df7a8a3786bd3695389b))
* **autofill:** collector honors maxSdkVersion and validates sdk ([a52ecac](https://github.com/EliaxZen/cofre/commit/a52ecac13367538f5961fdded7731460b16c61c8))
* **autofill:** collector keeps all same-rank signers ([9869ad7](https://github.com/EliaxZen/cofre/commit/9869ad70acbba703fa65042c6d6be198862b5bc8))
* **autofill:** deny untrusted browsers, clear pending saves on lock, keep only credential values ([0738e60](https://github.com/EliaxZen/cofre/commit/0738e60c83aa9a82fe540c07aff6d3192beefe2a))
* **autofill:** exec bit on psl scripts, skip IDN for ascii psl rules ([9216a70](https://github.com/EliaxZen/cofre/commit/9216a70b0b8aee22f7ec02f59135a810e9bf7ba3))
* **autofill:** ignore zero-sized nodes when parsing the form ([a74b30f](https://github.com/EliaxZen/cofre/commit/a74b30f8f695d743a0da39159e480c38ef4b60ff))
* **autofill:** no save for web-origin forms from non-browser requesters ([0ed7652](https://github.com/EliaxZen/cofre/commit/0ed76527b06b52a54d46b8d0f8e4195e94936964))
* **autofill:** pure ResponsePlan, cancel-safe callback and node cap ([cc96ae4](https://github.com/EliaxZen/cofre/commit/cc96ae47aada60a590d94ac00efdaa8b635e0a81))
* **autofill:** query launcher apps so requester signing certs are readable ([86a2e8f](https://github.com/EliaxZen/cofre/commit/86a2e8f26603afde69fb2e364292a48f991cdb01))
* **autofill:** sanitize line separators, generic web origin text, mark fresh-auth entry ([8fbd65f](https://github.com/EliaxZen/cofre/commit/8fbd65f0e30f3d028d3bb9e8333f99ae86492f54))
* **autofill:** save screen warns that an app link is not verified by the site ([11f5431](https://github.com/EliaxZen/cofre/commit/11f54310f1144736425a318a00073866d4ecb7d4))
* **autofill:** SaveConfirmActivity.onDestroy no longer clears another app's pending save ([a69c591](https://github.com/EliaxZen/cofre/commit/a69c591b33a8dfac7e51f6fa5715950172b1b48e))
* **autofill:** security review fixes (auth session token, untrusted web save, prompts) ([56d50dd](https://github.com/EliaxZen/cofre/commit/56d50dd9b35bcacf6a8365d23f5de633ee31b306))
* **autofill:** trusting a new signature replaces only the stale app link ([edb3a67](https://github.com/EliaxZen/cofre/commit/edb3a6763add2594f7dba0fba0c049b882c4cf3c))
* **autofill:** trustworthy registrable-domain check for weak matches ([57e2886](https://github.com/EliaxZen/cofre/commit/57e2886f4efbcd55cd92a292926d7fff292d99a5))
* **autofill:** WEB_IN_APP confirmation says the domain is declared by the app, not verified ([4593a8d](https://github.com/EliaxZen/cofre/commit/4593a8d60bd0cee2b6fc64bf6d8fcda852edb8aa))
* **security:** biometric prompt requires explicit confirmation ([a2428f2](https://github.com/EliaxZen/cofre/commit/a2428f232c1428af9d12a90282e878a64c2edafd))
* **security:** count text edits as interaction for inactivity lock ([e517162](https://github.com/EliaxZen/cofre/commit/e51716227246a61f043dd93f52080095bdeb8be1))
* **security:** keep biometrics on transient IO errors and recreate key after invalidation ([785657d](https://github.com/EliaxZen/cofre/commit/785657dd3645593414f7365880c57b35af6480c8))
* **security:** keep biometrics on transient IO errors and recreate key after invalidation ([fbf276a](https://github.com/EliaxZen/cofre/commit/fbf276a2e08ad840108f6376782ea2235ae405bf))
* **security:** keep biometrics on transient unlock errors and release prompt on stop ([43c5434](https://github.com/EliaxZen/cofre/commit/43c54342cb91ed1bdaa2793624c2a986f73249d5))
* **security:** lock on process stop even when MainActivity never started ([0eaac4d](https://github.com/EliaxZen/cofre/commit/0eaac4dedb1ebc231b2e64871891e50b3f8ed800))
* **security:** lock on process stop even when MainActivity never started ([ce55f8c](https://github.com/EliaxZen/cofre/commit/ce55f8caedc29032f56a6492084ef52a09c94953))
* **security:** renotify on missing bio.bin, rethrow cancellation, require onInvalidated ([bba497e](https://github.com/EliaxZen/cofre/commit/bba497e87c0f9745fa05d18b74b048fa956c59e1))
* **security:** setHideOverlayWindows tolerates SecurityException ([1b06f0a](https://github.com/EliaxZen/cofre/commit/1b06f0aaf0b6bd3b0b2a22e6af1351c431e1f5ff))
* **ui:** align Setup file picker guards with Settings ([a547154](https://github.com/EliaxZen/cofre/commit/a54715461f4e0ebac690352fb96bbe6138942323))
* **ui:** clear whole back stack on lock/unlock navigation ([9b63b8c](https://github.com/EliaxZen/cofre/commit/9b63b8c4fe8010e7e478555e28d761b38d254012))
* **ui:** delete the empty document when backup export fails ([6d09df6](https://github.com/EliaxZen/cofre/commit/6d09df657ec1f8dbafaedcfd752a8f9a19966fef))
* **ui:** DetailScreen drops the last item when the vault locks ([f35787a](https://github.com/EliaxZen/cofre/commit/f35787addbce479a598649d1a04675d766f880d0))
* **ui:** handle configuration changes in MainActivity without recreation ([2b6b01c](https://github.com/EliaxZen/cofre/commit/2b6b01c8690e2d9ed4099b3208304f837fb63d2e))
* **ui:** scope export cleanup to the write step; extend MainActivity configChanges ([0bf00fe](https://github.com/EliaxZen/cofre/commit/0bf00fe6943542ca045b17a0ed9c8f0e1cc27259))
* **ui:** v1 final review fixes (navigation, idle timer, export, rotation, favorites) ([9f351e4](https://github.com/EliaxZen/cofre/commit/9f351e4599da17ebe76c539dd5128d8fb3b32b67))


### Miscellaneous Chores

* release 2.0.0 ([6ce3d2e](https://github.com/EliaxZen/cofre/commit/6ce3d2e55a89396187cfa435fdc8b70dc5f5ff34))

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
