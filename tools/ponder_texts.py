"""Puts the texts of the Ponder scenes into the English language file. They are written in the code of client/ponder,
and Ponder itself only reads the language file. Run the self test with ATRF_ONLY=ponder first, which collects them."""
import json
from pathlib import Path

ROOT = Path(__file__).parent.parent
LANG = ROOT / 'src/main/resources/assets/atrf/lang/en_us.json'

texts = json.loads((ROOT / 'run-selftest/ponder-texts.json').read_text('utf-8'))
kept = {key: text for key, text in json.loads(LANG.read_text('utf-8')).items() if not key.startswith('atrf.ponder.')}
LANG.write_text(json.dumps(kept | texts, ensure_ascii=False, indent=2) + '\n', 'utf-8', newline='\n')
print(len(texts), 'texts')
