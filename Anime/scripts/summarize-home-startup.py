"""Summarize fresh ADB startup batches. gfxinfo percentiles are histogram bucket values."""
import argparse
import json
import re
import statistics
from pathlib import Path


def read(path):
    data = path.read_bytes()
    return data.decode('utf-16' if data.startswith((b'\xff\xfe', b'\xfe\xff')) else 'utf-8-sig')


def value(pattern, text, cast=int):
    match = re.search(pattern, text)
    return cast(match.group(1)) if match else None


def summarize(directory):
    runs = []
    for path in sorted(directory.glob('frames-*.txt')):
        run = path.stem.split('-')[-1]
        frames = read(path)
        log = read(directory / f'logcat-{run}.txt')
        process = value(r'Graphics info for pid (\d+)', frames)
        app_log = '\n'.join(line for line in log.splitlines() if re.search(rf'\s{process}\s+\d+\s', line))
        timings = re.findall(r'HomeContinuePerf: prepare=(\d+)ms apply=(\d+)ms items=(\d+)', app_log)
        memory = read(directory / f'memory-{run}.txt')
        main = frames.split('Window: com.example.anime/com.example.anime.MainActivity')[-1]
        runs.append({
            'run': int(run),
            'splash_total_ms': value(r'TotalTime: (\d+)', read(directory / f'start-{run}.txt')),
            'frames': value(r'Total frames rendered: (\d+)', frames),
            'janky_frames': value(r'Janky frames: (\d+)', frames),
            'p95_histogram_ms': value(r'95th percentile: (\d+)ms', frames),
            'p99_histogram_ms': value(r'99th percentile: (\d+)ms', frames),
            'main_p95_histogram_ms': value(r'95th percentile: (\d+)ms', main),
            'main_p99_histogram_ms': value(r'99th percentile: (\d+)ms', main),
            'main_frames': value(r'Total frames rendered: (\d+)', main),
            'main_janky_frames': value(r'Janky frames: (\d+)', main),
            'gc_count': app_log.count('GC freed'),
            'cache_refreshes': app_log.count('Memory cache refreshed synchronously'),
            'prewarm_sync_ms': value(r'prewarmed successfully in (\d+) ms', app_log),
            'prewarm_async_elapsed_ms': value(r'async startup completed in (\d+) ms', app_log),
            'home_prepare_apply_items': [[int(x) for x in timing] for timing in timings],
            'total_pss_kb': value(r'TOTAL PSS:\s+(\d+)', memory),
            'home_resumed': '.MainActivity' in read(directory / f'activity-{run}.txt'),
            'fatal_exception': 'FATAL EXCEPTION' in app_log,
        })
    result = {'directory': str(directory), 'runs': runs}
    for key in ('splash_total_ms', 'p95_histogram_ms', 'p99_histogram_ms', 'main_p95_histogram_ms', 'main_p99_histogram_ms', 'gc_count', 'cache_refreshes', 'total_pss_kb'):
        values = [run[key] for run in runs if run[key] is not None]
        result[f'median_{key}'] = statistics.median(values) if values else None
    total = sum(run['frames'] or 0 for run in runs)
    result['pooled_jank_percent'] = round(100 * sum(run['janky_frames'] or 0 for run in runs) / total, 2) if total else None
    main_total = sum(run['main_frames'] or 0 for run in runs)
    result['pooled_main_jank_percent'] = round(100 * sum(run['main_janky_frames'] or 0 for run in runs) / main_total, 2) if main_total else None
    return result


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('directories', nargs='+', type=Path)
    args = parser.parse_args()
    print(json.dumps([summarize(path) for path in args.directories], indent=2))
