# 真人面试官配置

新建面试时形象与音色绑定；历史会话保留已保存的音色。进入视频面试自动连接真人服务，设备和人物首帧均就绪后才允许开始。

## 音色

默认映射：DashScope 为星澜 Cherry / 远山 Ethan；DeepSeek 为星澜 stella / 远山 tide。
可在项目 `.env` 设置 `AVATAR_NOVA_DASHSCOPE_VOICE`、`AVATAR_ATLAS_DASHSCOPE_VOICE` 或对应的 `AVATAR_NOVA_DEEPSEEK_VOICE`、`AVATAR_ATLAS_DEEPSEEK_VOICE`，重启后端生效。应选择当前账号与 TTS 模型可用的不同男女音色。配置页的试听调用正式合成器，不使用浏览器默认朗读。

## 自然人物动态

仓库附带的是两张人物照片。照片循环模板仅支持音频驱动口型，不能产生真实的眨眼、转头和肩部动作。自然动作需要包含这些动作的视频模板；CSS 缩放和呼吸动画不等同于真实人物动态。

准备获得使用授权的同一人物 5–15 秒半身视频：镜头固定、自然眨眼和轻微头部/肩部动作、嘴部自然闭合、光线均匀，避免转头幅度大和遮挡面部。人物身份应与配置页预览一致；更换身份时同时替换 `frontend/public/avatars/` 中对应预览。

在 WSL Ubuntu 中启动（路径为 WSL 内可读的真实素材路径）：

```bash
export INTERVIEW_AVATAR_NOVA_VIDEO="/path/to/nova.mp4"
export INTERVIEW_AVATAR_ATLAS_VIDEO="/path/to/atlas.mp4"
export OPENTALKING_QUICKTALK_FPS=15
export OPENTALKING_QUICKTALK_MAX_LONG_EDGE=512
export OPENTALKING_QUICKTALK_RESOLUTION=256
bash scripts/opentalking/manage.sh stop
bash scripts/opentalking/manage.sh start
```

也可在 Windows PowerShell 中指定素材（先停止已有服务）：

```powershell
.\scripts\opentalking\manage.ps1 stop
.\scripts\opentalking\manage.ps1 start -NovaVideo "D:\avatar-assets\nova.mp4" -AtlasVideo "D:\avatar-assets\atlas.mp4" -Fps 15 -MaxLongEdge 512
```

启动器会转换视频模板、截取参考帧并更新人物 manifest。已有模板在后续启动时保留；同一路径素材变化会根据内容哈希重新转换。没有视频素材时保留照片模板，并明确提示。QuickTalk 在待机时循环模板帧，说话时驱动口型；前端在打断后静音但保持视频播放。

RTX 3060 6GB 建议先保持上述参数。可逐步测试 FPS 20、MAX_LONG_EDGE 768；这不是性能保证，需检查显存、首帧延迟和口型同步。不要将人像强行拉伸铺满横屏。

## 验证

重启后端并刷新前端，新建视频面试。分别选择两个人物试听；设备弹窗中人物就绪前开始按钮应禁用。确认开始后自我介绍引导应由真人播报。切换画中画/并排，检查人物、摄像头、设备工具栏和底部操作栏无交叠。

真人链路检查：

```bash
~/.local/share/interview-guide/opentalking/.venv/bin/python scripts/opentalking/smoke.py --output /tmp/interview-avatar-smoke
```

自然动作效果还应实际观察待机视频，冒烟测试的口型变化指标不能证明全身动态或三维效果。
