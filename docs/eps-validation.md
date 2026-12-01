## EPS conversion validation

Browser preflight run [46566640653](https://github.com/808builder/leaf-android/actions/runs/46566640653) succeeded using the pinned Ghostscript 10.08.0 WASM build and production `eps-worker.js`. The output artifact was independently inspected: one 100 × 80 pt PDF page, zero raster image objects, one filled blue vector rectangle covering the page; the rendered center pixel is RGB (0, 0, 255). This demonstrates correct crop and vector preservation for this synthetic fixture, not all EPS files.

Earlier Android test reports 46564858142 and 46565014546 failed with an empty WASM buffer; the supplied-file diagnostics confirmed `figs/fig12.eps` was present (118 bytes) and the SIAM ZIP compiled from `paper`. The explicit WASM binary fix is commit `a324144ffa859aa050f3ea6409cdd9acb5576b94`. The browser test confirms the corrected worker works; Android integration remains pending in runs [46565992096](https://github.com/808builder/leaf-android/actions/runs/46565992096) and [46566025340](https://github.com/808builder/leaf-android/actions/runs/46566025340). Do not label either APK verified before its tests pass.

Full user manuscript and physical-device validation, larger EPS workloads, dependency review and license compliance remain outstanding.
