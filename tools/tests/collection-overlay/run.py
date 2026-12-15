import argparse, os, runpy, subprocess, sys
from pathlib import Path

root = Path(__file__).resolve().parents[3]
here = root / 'build/overlay-check'
here.mkdir(exist_ok=True, parents=True)
common = runpy.run_path(str(root / 'tools/verify-anti-flc.py'))
failed = False
parser = argparse.ArgumentParser()
parser.add_argument('--fixture-only', action='store_true')
parser.add_argument('targets', nargs='*', choices=None)
args = parser.parse_args()
for target in args.targets or common['IDS']:
    if target not in common['IDS']:
        parser.error('Unknown target: ' + target)
    gradle, java = common['toolchain'](target)
    log = here / (target + ('.fixture.log' if args.fixture_only else '.log'))
    with log.open('w') as output:
        code = subprocess.call([gradle, '--offline', '--console=plain', '--max-workers=2', '-I',
                                str(root / 'tools/tests/collection-overlay/check.gradle'), 'overlayCheck', '--daemon',
                                *(['-PoverlayFixtureOnly'] if args.fixture_only else [])],
                               cwd=root/'versions'/target, env=dict(os.environ, JAVA_HOME=java,
                               GRADLE_USER_HOME=str(common['HOME'])), stdout=output, stderr=subprocess.STDOUT)
    print(target, code, flush=True)
    failed |= bool(code)
sys.exit(int(failed))
