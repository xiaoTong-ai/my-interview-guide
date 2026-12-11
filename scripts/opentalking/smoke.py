"""Local real-model smoke: REST + WebRTC video/audio + canonical WAV + cleanup.

Run with OpenTalking's venv; no LLM, STT or cloud TTS calls are made.
"""
import argparse
import asyncio
import io
import json
import wave
from pathlib import Path

import aiohttp
import numpy as np
from aiortc import RTCPeerConnection, RTCConfiguration, RTCSessionDescription
from PIL import Image


async def check(args):
    output = Path(args.output)
    output.mkdir(parents=True, exist_ok=True)
    pc = RTCPeerConnection(RTCConfiguration(iceServers=[]))
    tasks, frames, energies, events = [], [], [], []
    speaking = False
    sid = None
    timeout = aiohttp.ClientTimeout(total=150)
    async with aiohttp.ClientSession(timeout=timeout) as http:
        async def request(method, path, **kwargs):
            async with http.request(method, args.url + path, **kwargs) as response:
                data = await response.text()
                if response.status >= 400:
                    raise RuntimeError(f'{method} {path}: {response.status} {data[:400]}')
                return json.loads(data)

        @pc.on('track')
        def on_track(track):
            async def consume():
                while True:
                    frame = await track.recv()
                    if track.kind == 'video' and speaking and max(energies[-20:], default=0) > 100 and len(frames) < 100:
                        frames.append(frame.to_ndarray(format='rgb24'))
                    elif track.kind == 'audio' and speaking:
                        energies.append(float(np.max(np.abs(frame.to_ndarray().astype(np.float32)))))
            tasks.append(asyncio.create_task(consume()))

        async def consume_events(path):
            async with http.get(args.url + path) as response:
                async for raw in response.content:
                    line = raw.decode().strip()
                    if line.startswith('event:'):
                        events.append(line[6:].strip())

        try:
            session = await request('POST', '/sessions', json={
                'avatar_id': args.avatar, 'model': 'quicktalk', 'agent_enabled': False,
                'memory_enabled': False, 'knowledge_enabled': False,
                'tts_provider': 'edge', 'stt_provider': 'sensevoice'})
            sid = session['session_id']
            print('SESSION_CREATED', sid, flush=True)
            await request('POST', f'/sessions/{sid}/start', json={})
            pc.addTransceiver('video', direction='recvonly')
            pc.addTransceiver('audio', direction='recvonly')
            await pc.setLocalDescription(await pc.createOffer())
            answer = await request('POST', f'/sessions/{sid}/webrtc/offer', json={
                'sdp': pc.localDescription.sdp, 'type': pc.localDescription.type})
            await pc.setRemoteDescription(RTCSessionDescription(**answer))
            tasks.append(asyncio.create_task(consume_events(f'/sessions/{sid}/events')))
            for _ in range(200):
                if pc.connectionState == 'connected':
                    break
                await asyncio.sleep(.1)
            if pc.connectionState != 'connected':
                raise RuntimeError('WebRTC failed to connect: ' + pc.connectionState)
            if args.wav:
                wav = Path(args.wav).read_bytes()
            else:
                t = np.arange(24000 * 4) / 24000
                samples = (np.sin(2*np.pi*(220*t + 30*t*t)) *
                           (np.sin(2*np.pi*2*t) > 0) * 8000).astype('<i2')
                buf = io.BytesIO()
                with wave.open(buf, 'wb') as stream:
                    stream.setnchannels(1)
                    stream.setsampwidth(2)
                    stream.setframerate(24000)
                    stream.writeframes(samples.tobytes())
                wav = buf.getvalue()
            form = aiohttp.FormData()
            form.add_field('file', wav, filename='question.wav', content_type='audio/wav')
            speaking = True
            await request('POST', f'/sessions/{sid}/speak_flashtalk_audio', data=form)
            for _ in range(600):
                if len(frames) >= 20 and max(energies, default=0) > 100 and 'speech.ended' in events:
                    break
                await asyncio.sleep(.1)
            if len(frames) < 20 or max(energies, default=0) <= 100:
                raise RuntimeError(f'No real media output: frames={len(frames)}, audio={max(energies, default=0)}')
            first = frames[0]
            h, w = first.shape[:2]
            roi = lambda frame: frame[int(h*.43):int(h*.7), int(w*.3):int(w*.7)].astype(float)
            changes = [float(np.mean(np.abs(roi(frame)-roi(first)))) for frame in frames]
            best = int(np.argmax(changes))
            Image.fromarray(first).save(output / f'{args.avatar}-first.png')
            Image.fromarray(frames[best]).save(output / f'{args.avatar}-speaking.png')
            result = dict(avatar=args.avatar, connected=pc.connectionState, video_frames=len(frames),
                          width=w, height=h, audio_peak=max(energies), mouth_region_change=max(changes),
                          events=sorted(set(events)))
            (output / f'{args.avatar}-result.json').write_text(json.dumps(result, indent=2))
            print(json.dumps(result), flush=True)
            if max(changes) <= .2:
                raise RuntimeError('Video received but mouth region did not change')
            if 'speech.ended' not in events:
                raise RuntimeError('Missing playback completion event')
            await request('POST', f'/sessions/{sid}/interrupt', json={})
        finally:
            for task in tasks:
                task.cancel()
            await asyncio.gather(*tasks, return_exceptions=True)
            await pc.close()
            if sid:
                await request('DELETE', f'/sessions/{sid}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('--url', default='http://127.0.0.1:8000')
    parser.add_argument('--avatar', default='interview-nova')
    parser.add_argument('--output', required=True)
    parser.add_argument('--wav', help='Optional local canonical PCM WAV, otherwise generated tone')
    asyncio.run(check(parser.parse_args()))
