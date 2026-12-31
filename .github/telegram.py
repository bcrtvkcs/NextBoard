"""Posts NextBoard to Telegram as one message: the banner, the zip, the name, what is new folded below it, and a button to the release. Run by release.yml with the env
below: a release goes to the channel, a test build only to the author."""
import json
import os
import sys

BUTTON = 'https://github.com/AlirezaParsi/NextBoard/releases/tag/v'


def text(version, notes, test=''):
    """The post in Markdown, [test]: the number of a test build. No commit in it, also not for a test build."""
    parts = ['![](tg://photo?id=banner)', '![](tg://document?id=zip "For KernelSU, APatch and Magisk, with Zygisk")', f'## NextBoard {version}']
    if test:
        parts.append(f'**Test build {test}**')
    if notes.strip():
        # without the blank lines Telegram does not read Markdown inside <details>
        parts.append(f"<details><summary>What's new</summary>\n\n{notes.strip()}\n\n</details>")
    return '\n\n'.join(parts)


def send(markdown, module, buttons):
    import requests
    files = {}
    for name, path in {'banner': 'art/banner.png', 'thumb': 'art/thumb.jpg', 'zip': module}.items():
        with open(path, 'rb') as f:
            files[name] = (os.path.basename(path), f.read())
    data = {
        'chat_id': os.environ['TELEGRAM_CHAT_ID'],
        'rich_message': json.dumps({'markdown': markdown, 'skip_entity_detection': True, 'media': [
            {'id': 'banner', 'media': {'type': 'photo', 'media': 'attach://banner'}},
            {'id': 'zip', 'media': {'type': 'document', 'media': 'attach://zip', 'thumbnail': 'attach://thumb'}}]}),
        'reply_markup': json.dumps({'inline_keyboard': [[{'text': t, 'url': u} for t, u in buttons]] if buttons else []}),
    }
    for attempt in range(1, 4):
        try:
            reply = requests.post(f"https://api.telegram.org/bot{os.environ['TELEGRAM_TOKEN']}/sendRichMessage", data=data, files=files, timeout=60).json()
            break
        except requests.ConnectionError as e:
            # the upload can stall. Not tried again when only the answer is late: the post may be out already
            print(f'attempt {attempt} failed: {type(e).__name__}')
            if attempt == 3:
                sys.exit('could not upload to Telegram')
    if not reply.get('ok'):
        sys.exit(f"Telegram refused the post: {reply.get('error_code')} {reply.get('description')}")
    print('sent', reply['result']['message_id'])


if __name__ == '__main__':
    version, module, test = os.environ['VERSION'], os.environ['ZIP'], os.environ.get('TEST', '')
    with open(os.environ['NOTES'], encoding='utf-8') as f:
        notes = f.read()
    send(text(version, notes, test), module, [] if test else [('Release page', BUTTON + version)])
