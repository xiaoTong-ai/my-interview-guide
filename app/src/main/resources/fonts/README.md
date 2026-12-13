# PDF fonts

`ZhuqueFangsong-Regular.ttf` is the existing primary font for Chinese report text.

`NotoSansSymbols-Regular.ttf` supplies glyphs missing from the primary font,
including circled numbers such as ①②③. Fonts used in a report are embedded in the
PDF; generation does not require fonts installed on the server or client.

Noto Sans Symbols is licensed under the SIL Open Font License 1.1, included in
`OFL-NotoSansSymbols.txt`. The font is an unmodified copy from
[notofonts/noto-fonts](https://github.com/notofonts/noto-fonts/blob/main/hinted/ttf/NotoSansSymbols/NotoSansSymbols-Regular.ttf),
Git blob `443ca5e0969742a263c9fe77952f1a8c036f82ea`.


## Noto Sans SC（简历原稿样式）

- 来源：[Google Fonts / Noto Sans SC](https://github.com/google/fonts/tree/main/ofl/notosanssc)。
- 许可证：SIL OFL，全文见 `OFL-NotoSansSC.txt`。
- 由官方 `NotoSansSC[wght].ttf` 使用 fontTools 4.69.1 静态实例化为 400（Regular）和 700（Bold）；保留原许可与版权信息。
- 用于原稿实际采用 Noto Sans SC 时补齐完整字形，使增删内容可以自动换行分页。应用运行期间不请求外部字体服务，也不上传简历。
