# Third-party notices · 第三方材料

Android 应用只打包本项目和构建工具生成的代码，另附下列字体资源。未附带 Android SDK、JDK 或测试浏览器。源码仓库不含 JAR。桌面运行依赖由 setup.sh 从 Maven Central 下载，校验值见 dependencies.sha256。再分发依赖时请保留各自的许可、版权和通知。

- org.json:json:20240303。JAR 内的 Maven POM 标记 Public Domain。[上游许可](https://github.com/stleary/JSON-java/blob/20240303/LICENSE)
- org.xerial:sqlite-jdbc:3.46.1.0。Apache-2.0，含 David Crawshaw 的 Zentus 声明。许可见 JAR 内 META-INF/maven/org.xerial/sqlite-jdbc/LICENSE 和 LICENSE.zentus。
- org.slf4j:slf4j-api:2.0.13 与 org.slf4j:slf4j-nop:2.0.13。MIT，QOS.ch Sarl。许可见各 JAR 内 META-INF/LICENSE.txt。

Robolectric、JUnit、Playwright 与 Chromium 仅供开发测试，不随源码提供。Android SDK 的使用受其自身条款约束。

|用途|版本和来源|验证|
|---|---|---|
|桌面|[JSON-java](https://repo.maven.apache.org/maven2/org/json/json/20240303/)、[sqlite-jdbc](https://repo.maven.apache.org/maven2/org/xerial/sqlite-jdbc/3.46.1.0/)、[SLF4J](https://repo.maven.apache.org/maven2/org/slf4j/) 上述版本|[运行与 SDK 校验值](dependencies.sha256)|
|Android 构建|[Build Tools 35.0.0 Linux](https://dl.google.com/android/repository/build-tools_r35_linux.zip)、[platform 35 r2](https://dl.google.com/android/repository/platform-35_r02.zip)|[运行与 SDK 校验值](dependencies.sha256)|
|Android 测试|Robolectric 4.14.1、JUnit 4.13.2、API 34 与 35 测试框架及依赖，来自 Maven Central 和 Google Maven|[完整 URL 和 SHA-256](tests/robo.sha256)|
|Python 测试|[PyPI](https://pypi.org/) 上的 Playwright 1.53.0、fontTools 4.61.1 和传递依赖|[CPython 3.12 Linux x86-64 wheel 及 SHA-256](tests/requirements.txt)|
|浏览器测试|Playwright 安装的 Chromium Headless Shell 138.0.7204.23，构建号 1179|由 Playwright 版本确定，仓库不单独固定浏览器二进制摘要|

CI 工作流按提交固定 GitHub Actions。操作系统、JDK 21 和 Python 3.12 的补丁版本随运行环境变化。


## 原创插图及字体

参考 [Meowcal Sub 的 Sketch](https://github.com/PeterShanxin/Meowcal-Sub/tree/main/src/assets/sketch) 的视觉语言。查阅了 cup.svg、noodles.svg、home-art.ts、sketch.css、sketch-controls.css、sketch-tokens.css、art.css 及插图生成脚本。其 [LICENSE-NOTICE](https://github.com/PeterShanxin/Meowcal-Sub/blob/main/LICENSE-NOTICE.md) 规定社区源码使用 AGPL-3.0-only，名称与商标另行管理。没有复制、分发其图稿、标志或生成器。此版小鸟、钱包、硬币、账本、柱图、票据和铅笔均重新设计并用本项目的路径描述绘制。开发源见 tests/illustrate.py、tests/PocketArt.template。只在修改插图时运行 python3 tests/illustrate.py，输出为 Android Canvas 及 Web 内联 SVG 的绘制数据，两端无需安装额外绘图库。

启动图标 [mark_front.xml](android/res/drawable/mark_front.xml) 为本项目自绘的猫耳小票。导航和分类图形由项目内的路径数据绘制。模拟收据由测试代码生成。没有捆绑第三方图片或图标库。

## 妙绘标题字形

Copyright 2018 The ZCOOL KuaiLe Project Authors (https://github.com/googlefonts/zcool-kuaile)

字形来自 [站酷快乐体 ZCOOL KuaiLe Regular 2.001](https://github.com/google/fonts/tree/main/ofl/zcoolkuaile)。[源文件](https://raw.githubusercontent.com/google/fonts/main/ofl/zcoolkuaile/ZCOOLKuaiLe-Regular.ttf) 的 SHA-256 为 `812a6fc1fe54b6d73a419245c32dfeba8aa33104d5be90d1cf6af082007cb71d`。源文件未随包提供。修改后的字体沿用 SIL Open Font License 1.1。完整版权及许可原文随 android/assets/OFL.txt（APK 中为 assets/OFL.txt）分发，与[上游原文](https://github.com/google/fonts/blob/main/ofl/zcoolkuaile/OFL.txt) 一致，SHA-256 为 `538078469839b4a2e7ad22bef4ebe41681a4e53749bb2a072144024f1d6d703d`。字体的开放许可独立于应用授权。

使用 fontTools 4.61.1 从源字体保留 47 个固定简体标题汉字、52 个拉丁英文字母及空格，去除未用字形、提示和排版表并改内部名称为 Pocket Journal Titles。android/assets/journal.ttf 共 12,528 字节，SHA-256 为 `ac233cb81abe35cda8298feff79b6b6baeb389e094ec1ceb132914ff56900d66`。用 `python3 tests/subset_titles.py 原始字体路径` 可选重建，再以 `python3 tests/check_titles.py` 检查。上游分支可能更新，需使用摘要相符的文件。日常编译与运行无需 fontTools。

Android 从 assets 读取，Web 通过应用自身的本机回环地址提供同一文件。只有妙绘跟随主题时的字标和固定标题使用子集。正文和输入保留系统字库，未覆盖字形使用设备回退，金额用系统等宽字体。无外部字体服务。

## Optional relay development

[Miniflare 4.20250927.0](https://www.npmjs.com/package/miniflare/v/4.20250927.0) (MIT) runs Workers locally with [workerd](https://github.com/cloudflare/workerd) 1.20250927.0 (Apache-2.0). Development only. The npm registry origins, transitive packages and integrity digests are in relay/package-lock.json. About 147 MiB installed on this Linux x86-64 test host. No npm dependency is bundled in Android or the desktop app. The Worker module uses the platform Durable Object and Web Crypto APIs. The clients use platform JCA. Offline ledger use needs no relay or Node.js.
