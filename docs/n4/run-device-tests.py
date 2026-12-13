"""Run Social instrumentation on one authorized device; no install, data reset, or permission changes.

Some Xiaomi versions block ActivityScenario's initial background launch. The helper
opens only the Social Demo launcher through ADB when a UI test is waiting for it.
"""
import argparse
import pathlib
import subprocess
import sys
import threading
import time

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--adb', default='adb')
parser.add_argument('--serial', help='Required only when multiple devices are connected')
parser.add_argument('--package', default='com.example.androidmessageapp.demo.conversations', choices=[
    'com.example.androidmessageapp.demo.conversations', 'com.example.androidmessageapp'])
parser.add_argument('--class-name', default=','.join('com.example.androidmessageapp.social.' + name for name in (
    'SocialLifecycleInstrumentedTest', 'SocialRaceInstrumentedTest', 'SocialUiJourneyInstrumentedTest',
    'SocialCallRecoveryInstrumentedTest', 'SocialConversationRecoveryInstrumentedTest', 'SocialShellLifecycleInstrumentedTest')))
args = parser.parse_args()
if not all(name.startswith('com.example.androidmessageapp.social.') for name in args.class_name.split(',')):
    parser.error('Only Social test classes are supported')
if not args.serial:
    devices = subprocess.check_output([args.adb, 'devices'], text=True).splitlines()[1:]
    connected = [line.split()[0] for line in devices if len(line.split()) >= 2 and line.split()[1] == 'device']
    if len(connected) != 1:
        parser.error('Connect one authorized device, or pass --serial explicitly')
    args.serial = connected[0]

repository = pathlib.Path(__file__).resolve().parents[2]
directory = repository / 'app/build/social-device-qa'
directory.mkdir(parents=True, exist_ok=True)
log_path = directory / 'instrumentation-final.log'
base = [args.adb, '-s', args.serial]
active = {'test': None}
guard = threading.Lock()
workers = []

def bootstrap(test):
    time.sleep(.8)
    with guard:
        if active['test'] != test:
            return
    result = subprocess.run(base + ['shell', 'dumpsys', 'activity', 'activities'], capture_output=True, text=True, encoding='utf-8', errors='replace')
    resumed = [line for line in result.stdout.splitlines() if 'topResumedActivity=' in line]
    if any(args.package + '/' in line for line in resumed):
        return
    with guard:
        if active['test'] != test:
            return
    subprocess.run(base + ['shell', 'am', 'start', '-a', 'android.intent.action.MAIN', '-c', 'android.intent.category.LAUNCHER',
                           '-f', '0x10008000', '-n', args.package + '/com.example.androidmessageapp.feature.social.demo.SocialDemoActivity'],
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

command = base + ['shell', 'am', 'instrument', '-w', '-r', '-e', 'class', args.class_name,
                 args.package + '.test/androidx.test.runner.AndroidJUnitRunner']
current_class = current_method = ''
process = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, encoding='utf-8', errors='replace')
with log_path.open('w', encoding='utf-8') as log:
    for line in process.stdout:
        log.write(line)
        log.flush()
        if line.startswith('INSTRUMENTATION_STATUS: class='):
            current_class = line.strip().split('=', 1)[1]
        if line.startswith('INSTRUMENTATION_STATUS: test='):
            current_method = line.strip().split('=', 1)[1]
            print(current_method, flush=True)
        if line.strip() == 'INSTRUMENTATION_STATUS_CODE: 1':
            token = (current_class, current_method)
            with guard:
                active['test'] = token
            if current_class.endswith(('SocialLifecycleInstrumentedTest', 'SocialUiJourneyInstrumentedTest')):
                worker = threading.Thread(target=bootstrap, args=(token,))
                workers.append(worker)
                worker.start()
        elif line.startswith('INSTRUMENTATION_STATUS_CODE:'):
            with guard:
                active['test'] = None
        if 'OK (' in line or 'FAILURES!!!' in line or 'stack=' in line:
            print(line.strip(), flush=True)
process.wait()
for worker in workers:
    worker.join()
report = log_path.read_text(encoding='utf-8')
if process.returncode != 0 or 'OK (' not in report or 'FAILURES!!!' in report or 'Process crashed' in report:
    print(report[-15000:])
    sys.exit(1)
print('PASS: ' + str(log_path))
