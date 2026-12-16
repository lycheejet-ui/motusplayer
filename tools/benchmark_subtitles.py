#!/usr/bin/env python3
"""Compare the recorded baseline and current subtitle code in separate JVMs."""
import argparse
import json
import os
from pathlib import Path
import shutil
import statistics
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--rounds', type=int, default=3)
parser.add_argument('--output', type=Path, default=ROOT / 'build/reports/subtitle-benchmark')
args = parser.parse_args()
if args.rounds < 1:
    parser.error('--rounds must be positive')
args.output.mkdir(parents=True, exist_ok=True)
results = {'baseline': {}, 'current': {}}
with tempfile.TemporaryDirectory(prefix='motus-subtitle-benchmark-') as directory:
    baseline = Path(directory)
    shutil.copytree(str(ROOT / 'core-model'), str(baseline / 'core-model'),
                    ignore=shutil.ignore_patterns('build', '.gradle'))
    shutil.copyfile(str(ROOT / 'docs/engineering-20261214/SubtitleTimeline.before.kt.txt'),
                    str(baseline / 'core-model/src/main/java/com/motusplayer/core/model/SubtitleTimeline.kt'))
    shutil.copyfile(str(ROOT / 'gradle.properties'), str(baseline / 'gradle.properties'))
    catalog = json.dumps(str(ROOT / 'gradle/libs.versions.toml'))
    (baseline / 'settings.gradle.kts').write_text('''
pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositories { google(); mavenCentral() }
    versionCatalogs { create("libs") { from(files(%s)) } }
}
rootProject.name = "MotusSubtitleBaseline"
include(":core-model")
''' % catalog)
    for index in range(args.rounds):
        for label, project in [('baseline', baseline), ('current', ROOT)]:
            log = args.output / ('%s-%d.log' % (label, index + 1))
            command = [str(ROOT / 'gradlew'), '-p', str(project),
                       ':core-model:benchmarkSubtitles', '--offline', '--console=plain']
            with log.open('w') as output:
                subprocess.run(command, cwd=str(ROOT), stdout=output,
                               stderr=subprocess.STDOUT, check=True)
            for line in log.read_text().splitlines():
                if line.startswith(('srt,', 'ass,')):
                    fmt, count, median, p90, allocated = line.split(',')
                    key = fmt + '-' + count
                    results[label].setdefault(key, []).append({
                        'median_ms': float(median), 'p90_ms': float(p90),
                        'allocated_bytes_per_call': int(allocated)})
            print('%s round %d complete: %s' % (label, index + 1, log), flush=True)
summary = {}
for key in sorted(results['baseline']):
    old = results['baseline'][key]
    new = results['current'][key]
    summary[key] = {}
    for field in ['median_ms', 'p90_ms', 'allocated_bytes_per_call']:
        before = statistics.median(row[field] for row in old)
        after = statistics.median(row[field] for row in new)
        summary[key][field] = {'before': before, 'after': after,
                              'reduction_percent': (1 - after / before) * 100}
(args.output / 'results.json').write_text(json.dumps({'runs': results, 'summary': summary}, indent=2) + '\n')
print(json.dumps(summary, indent=2))
