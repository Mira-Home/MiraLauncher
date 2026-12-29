"""Many messages, then none: does memory come back? told.py "told <new|old>"."""
import sys, common
from common import *
import memory_layout
common.layout = memory_layout.layout
src = open('leaks.py').read(); exec(re.search(r'^def pid\(\).*?(?=^def dump)', src, re.S | re.M)[0])
MSG = 'com.google.android.apps.messaging'
begin(); reset({'badge_style': 'COUNT'}); home(4); K = ('total', 'java', 'native', 'alloc', 'proxies', 'local', 'files', 'activities', 'views')
def there(): return len(re.findall(r'NotificationRecord\([^)]*pkg=', sh('dumpsys notification --noredact')))
def note(what): m = measure(); say(f'{what}: {there()} notifications', {k: m[k] for k in K if k in m}, 'pid', m['pid']); return m
def clear(): sh(f'am force-stop {MSG}'); time.sleep(3); d.press('home'); time.sleep(3)
clear(); note('start'); i = 0
for r in range(4):
    for q in range(40): adb('emu', 'sms', 'send', f'555{1000 + i}', 'Hello again'); i += 1; time.sleep(.7)
    time.sleep(3); note(f'after {i} messages')
    if r % 2: clear(); note('all gone'); note('a moment later')
say('RESULT', sys.argv[1], 'done in', int(time.time() - T0)); crashes()
