"""Prints what a release says about itself: notes.py <version> <the changelog as it was in the release before>

A pre-release gets the lines that are new since then. A release gets its own section of the changelog as it is written there, or the lines of
"Unreleased".
"""
import re
import sys


def sections(text):
    """{section: [(group, line)]}, with a line that goes on below joined into one. Points under a point stay with it, each in a line of its own."""
    out, section, group = {}, None, ''
    for line in text.splitlines():
        if line.startswith('## '): section, group = line[3:].strip(), ''; out[section] = []
        elif line.startswith('### '): group = line[4:].strip()
        elif section is None: continue
        elif line.startswith('- '): out[section].append((group, line))
        elif line.startswith('  ') and line.strip() and out[section]: g, before = out[section][-1]; out[section][-1] = (g, before + ('\n  ' if line.strip().startswith('- ') else ' ') + line.strip())
    return out


def written(version, text):
    """The section about this version, word for word. GitHub would show each line break, so that every paragraph and point becomes one line."""
    found = re.search(rf'^## {re.escape(version)}\n(.*?)(?=^## |\Z)', text, re.M | re.S)
    return re.sub(r'(?<=\S)\n(?=[^\s#-])(?!\d+\. )', ' ', re.sub(r'\n +(?=\S)(?!- )', ' ', found[1])).strip() if found else ''


def notes(version, now, before):
    if '-' not in version and written(version, now): return written(version, now)
    now = sections(now)
    lines = now.get(version) or now.get('Unreleased', [])
    if re.search('-', version):
        known = {line for s in sections(before).values() for _, line in s}
        lines = [x for x in lines if x[1] not in known]
    if not lines: return 'Nothing new to see: this build only has changes under the hood.'
    groups = list(dict.fromkeys(g for g, _ in lines))
    return '\n\n'.join((f'### {g}\n\n' if g else '') + '\n'.join(line for h, line in lines if h == g) for g in groups)


if __name__ == '__main__':
    print(notes(sys.argv[1], open('CHANGELOG.md').read(), open(sys.argv[2]).read()))
