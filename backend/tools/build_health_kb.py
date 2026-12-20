"""
Builds the knowledge base of the guest health chatbot (owner: Hagar) -> backend/src/main/resources/health-kb/health-kb.json

The chatbot may ONLY answer from these trusted sources (see docs/AI-FEATURES.md, "Health questions"):
  * IFRC International First Aid, Resuscitation and Education Guidelines 2025 (the practical parts of every first-aid topic)
  * MedlinePlus (U.S. National Library of Medicine) health-topic summaries   -> fetch_medlineplus.py makes the JSON
  * CDC Yellow Book 2026 (CDC Health Information for International Travel)  -> optional: chapter pages saved from a browser

Every piece of text ("chunk") is stored with its source, title, section, link and page, and with an embedding made by
Gemini's free embedding model. At run time the backend embeds the guest's question with the SAME model, finds the closest
chunks and lets Gemini answer from those chunks only – the citations come from the chunks, not from the model.

Usage (from backend/; the key is read from the environment, e.g. `set -a; . ./.env; set +a`):
  python tools/build_health_kb.py --ifrc PATH/guidelines-2025.pdf|.txt --medlineplus PATH/topics.json [--yellowbook DIR]
                                  [--model gemini-embedding-001] [--out src/main/resources/health-kb/health-kb.json]
  --no-embed  writes the chunks without vectors (to look at the text; the backend then answers with keyword search only)

Needs Python 3.10+; reading the PDF needs `pip install pypdfium2` (or give the .txt made earlier).
"""
import argparse
import base64
import datetime
import glob
import html
import json
import math
import os
import re
import struct
import sys
import time
import urllib.error
import urllib.request

IFRC_URL = ("https://www.ifrc.org/sites/default/files/2026-03/"
            "IFRC%20International%20First%20Aid,%20Resuscitation%20and%20Education%20Guidelines%202025.pdf")

SOURCES = {
    "ifrc": {
        "name": "International First Aid, Resuscitation and Education Guidelines 2025",
        "publisher": "International Federation of Red Cross and Red Crescent Societies (IFRC)",
        "url": IFRC_URL,
        "licence": "© IFRC 2025. Copies of all or part may be made for non-commercial use, providing the source is "
                   "acknowledged. Commercial use needs IFRC's permission (secretariat@ifrc.org).",
    },
    "medlineplus": {
        "name": "MedlinePlus health topics",
        "publisher": "U.S. National Library of Medicine (NIH)",
        "url": "https://medlineplus.gov/",
        "licence": "Health-topic summaries are in the public domain. Courtesy of MedlinePlus.gov; "
                   "no endorsement by NLM is implied.",
    },
    "yellowbook": {
        "name": "CDC Yellow Book 2026: Health Information for International Travel",
        "publisher": "U.S. Centers for Disease Control and Prevention (CDC)",
        "url": "https://www.cdc.gov/yellow-book/",
        "licence": "Text written by CDC staff is in the public domain; credit CDC. The printed edition is "
                   "© Oxford University Press.",
    },
}

# The first-aid topics of the IFRC guidelines and the PDF page each starts on (from its topic index, pages 4-5).
# Left out: the chapters on first aid education and on contexts (for course designers, not for guests).
IFRC_TOPICS = [
    ("General approach", 114), ("Psychological first aid", 129), ("Hand hygiene", 136), ("Oxygen administration", 141),
    ("Unresponsive and breathing normally", 152), ("Unresponsive and abnormal breathing (adolescent and adult)", 158),
    ("Unresponsive and abnormal breathing (baby and child)", 186),
    ("Unresponsive and abnormal breathing when a defibrillator is available", 196),
    ("Unresponsive and abnormal breathing with suspected opioid overdose", 207), ("Drowning", 215),
    ("Breathing difficulties", 232), ("Choking", 238), ("Asthma attack", 245), ("Croup", 250),
    ("Severe bleeding", 256), ("Chest and abdomen injuries", 267), ("Amputation", 271), ("Cuts and grazes", 275),
    ("Dental avulsion", 280), ("Friction blisters", 283), ("Burns", 288), ("Flash eye", 299),
    ("Fractures, sprains and strains", 301), ("Spinal injury", 307), ("Head injury and concussion", 312),
    ("Acute lower back pain", 318), ("Mammal bites", 323), ("Insect bites or stings", 326),
    ("Aquatic animal injuries", 334), ("Snakebites", 340), ("Poisoning", 346), ("Nosebleeds", 354),
    ("Chest pain (cardiac)", 358), ("Stroke", 366), ("Allergic reaction and anaphylaxis", 376), ("Shock", 388),
    ("Diabetic emergency (hypoglycemia)", 391), ("Seizure", 396), ("Feeling faint", 401), ("Fever", 406),
    ("Abdominal pain", 412), ("Emergency childbirth", 418), ("Sore throat", 428), ("Earache", 433),
    ("Headache", 436), ("Hiccups", 441),
    ("Hyperthermia", 446), ("Dehydration", 454), ("Hypothermia", 461), ("Frostbite", 467), ("Altitude sickness", 470),
    ("Decompression illness", 475), ("Motion sickness", 479),
    ("Traumatic event", 486), ("Suicidal ideation", 493), ("Acute grief", 503), ("Anxiety and panic", 515),
]
IFRC_END_PAGE = 523  # glossary

SECTION_HEADINGS = ["Key action", "Key actions", "Introduction", "Guidelines", "Good practice points",
                    "Chain of survival behaviours", "Prevent and prepare", "Early recognition", "First aid steps",
                    "Local adaptation", "Access help", "Recovery"]
STOP_HEADINGS = ["Education considerations", "Evidence to decision summary", "Summary of evidence", "References"]

# MedlinePlus searches that found an unrelated topic (fetch_medlineplus.py takes the first hit)
MEDLINEPLUS_SKIP = {"Shoulder Injuries and Disorders", "Alcohol Use Disorder (AUD)", "Older Adult Mental Health"}

MAX_CHARS = 1400  # one chunk: a few paragraphs, so the excerpts sent to Gemini stay small


# ---------------------------------------------------------------- IFRC ----------------------------------------------

def read_ifrc_pages(path):
    """{page number: text}. From the PDF (pypdfium2) or from a .txt with <<<PAGE n>>> markers."""
    if path.lower().endswith(".pdf"):
        import pypdfium2  # pip install pypdfium2
        pdf = pypdfium2.PdfDocument(path)
        return {i + 1: pdf[i].get_textpage().get_text_range() for i in range(len(pdf))}
    pages, current = {}, None
    for line in open(path, encoding="utf-8"):
        m = re.match(r"<<<PAGE (\d+)>>>", line)
        if m:
            current = int(m.group(1))
            pages[current] = ""
        elif current is not None:
            pages[current] += line
    return pages


def clean_ifrc_line(line):
    line = line.replace("\r", "").rstrip()
    if re.match(r"^\d+ \| International first aid, resuscitation and education guidelines 2025", line):
        return None  # page footer (even pages)
    if re.match(r"^[A-Z][A-Z &]+ \| \d+\s*$", line):
        return None  # page footer (odd pages)
    line = re.sub(r"(?<=[.)\w])\*+(?=\s|$)", "", line)  # evidence markers * and **
    return line


def norm(text):
    return re.sub(r"\s+", " ", text).strip().lower()


def find_start(pages, title, indexed):
    """The page where the topic's title stands on a line of its own (the topic index is sometimes a page off)."""
    for p in [indexed] + [indexed + d for d in (1, -1, 2, 3, -2, 4, 5)]:
        if title_line(pages.get(p, "").splitlines(), title) >= 0:
            return p
    print("  ! title not found near page", indexed, ":", title, file=sys.stderr)
    return indexed


def title_line(lines, title):
    """Index of the line that holds the title (a long title wraps onto the next line); -1 if none."""
    for i, line in enumerate(lines):
        if norm(line) == norm(title):
            return i
        nxt = next((j for j in range(i + 1, min(i + 3, len(lines))) if lines[j].strip()), None)
        if line.strip() and nxt is not None and norm(line + " " + lines[nxt]) == norm(title):
            return nxt
    return -1


def ifrc_sections(title, lines):
    """[(section, text)] of one topic, until 'Education considerations'."""
    sections, name, buf = [], "Overview", []
    first = title_line(lines, title)
    for raw in lines[first + 1:]:
        line = clean_ifrc_line(raw)
        if line is None:
            continue
        s = line.strip()
        if s in STOP_HEADINGS:
            break
        if s in SECTION_HEADINGS:
            if buf:
                sections.append((name, buf))
            name, buf = s, []
            continue
        if s:
            buf.append(s)
    if buf:
        sections.append((name, buf))
    result = []
    for name, buf in sections:
        if name == "Overview" and len(sections) > 1 and len(" ".join(buf)) < 300:
            continue  # only a cross-reference to the sister topic
        if name == "Chain of survival behaviours" and not buf:
            continue
        text = join_lines(buf)
        if len(text) > 40:
            result.append((name, text))
    return result


def join_lines(lines):
    """PDF lines -> paragraphs: a bullet or a numbered step starts a new line, other lines continue the sentence."""
    out = ""
    for s in lines:
        heading = len(s) < 60 and s[:1].isupper() and not s.endswith((".", ",", ";")) and out.endswith((".", ":"))
        if re.match(r"^(●|•|-|\d+\.)\s", s) or not out or heading:
            out += ("\n" if out else "") + s.replace("● ", "• ")
        else:
            out += (" " if not out.endswith("-") else "") + s
    out = re.sub(r"\s*\((?:[^()]*?\d{4}[a-z]?)(?:;[^()]*?\d{4}[a-z]?)*\)", "", out)  # (Author et al., 2016; …)
    return re.sub(r"[ \t]+", " ", out).strip()


def ifrc_chunks(path):
    pages = read_ifrc_pages(path)
    chunks = []
    starts = [find_start(pages, t, p) for t, p in IFRC_TOPICS] + [IFRC_END_PAGE]
    for i, (title, _) in enumerate(IFRC_TOPICS):
        first = starts[i]
        last = starts[i + 1]
        lines = []
        for p in range(first, last + 1):
            lines.extend(pages.get(p, "").splitlines())
            if p == last:
                break
        sections = ifrc_sections(title, lines)
        if not sections:
            print("  ! no text found for IFRC topic", title, file=sys.stderr)
        for group in group_sections(sections):
            names = " · ".join(dict.fromkeys(n for n, _ in group))
            for part in split_long("\n\n".join(f"{n}:\n{t}" for n, t in group)):
                chunks.append({"source": "ifrc", "title": title, "section": names, "url": IFRC_URL + f"#page={first}",
                               "page": first, "text": part})
    return merge_small(chunks)


def merge_small(chunks, small=300):
    """A piece shorter than `small` characters is joined to the next piece of the same topic (or to the one before)."""
    out = []
    for c in chunks:
        if out and out[-1]["title"] == c["title"] and len(out[-1]["text"]) < small \
                and len(out[-1]["text"]) + len(c["text"]) < MAX_CHARS * 1.6:
            prev = out.pop()
            c = {**c, "section": " · ".join(dict.fromkeys((prev["section"] + " · " + c["section"]).split(" · "))),
                 "text": prev["text"] + "\n\n" + c["text"]}
        elif out and out[-1]["title"] == c["title"] and len(c["text"]) < small \
                and len(out[-1]["text"]) + len(c["text"]) < MAX_CHARS * 1.6:
            prev = out.pop()
            c = {**prev, "section": " · ".join(dict.fromkeys((prev["section"] + " · " + c["section"]).split(" · "))),
                 "text": prev["text"] + "\n" + c["text"]}
        out.append(c)
    return [c for c in out if len(re.sub(r"^[\w ·]+:\s*$", "", c["text"], flags=re.M).strip()) > 60]


def group_sections(sections):
    """Neighbouring small sections share a chunk (a key action alone is too short to be found well)."""
    groups, current, size = [], [], 0
    for name, text in sections:
        if current and size + len(text) > MAX_CHARS:
            groups.append(current)
            current, size = [], 0
        current.append((name, text))
        size += len(text)
    if current:
        groups.append(current)
    return groups


def split_long(text):
    """Cuts a too-long text at line ends (bullets) into pieces of at most about MAX_CHARS."""
    if len(text) <= MAX_CHARS * 1.3:
        return [text]
    parts, current = [], ""
    for line in text.split("\n"):
        while len(line) > MAX_CHARS:  # one very long paragraph: cut at a sentence end
            cut = line.rfind(". ", 0, MAX_CHARS)
            cut = cut + 1 if cut > MAX_CHARS // 2 else MAX_CHARS
            if current:
                parts.append(current)
                current = ""
            parts.append(line[:cut].strip())
            line = line[cut:].strip()
        if current and len(current) + len(line) > MAX_CHARS:
            parts.append(current)
            current = ""
        current += ("\n" if current else "") + line
    if current:
        parts.append(current)
    return [p for p in parts if p.strip()]


# ---------------------------------------------------------------- MedlinePlus / Yellow Book -------------------------

def medlineplus_chunks(path):
    chunks = []
    for topic in json.load(open(path, encoding="utf-8")):
        title = re.sub(r"\s+'s\b", "'s", re.sub(r"\(\s*(.*?)\s*\)", r"(\1)", topic["title"]))  # "Traveler 's Health"
        if title in MEDLINEPLUS_SKIP or not topic.get("summary"):
            continue
        summary = re.sub(r"\s+([,.:;!?])", r"\1", topic["summary"])
        lines = sentences_to_lines(summary).split("\n")
        while lines and len(lines[-1]) < 90 and not lines[-1].rstrip().endswith((".", "!", "?")):
            lines.pop()  # the agency that wrote the summary, e.g. "Food and Drug Administration"
        for part in split_long("\n".join(lines)):
            chunks.append({"source": "medlineplus", "title": title, "section": "Summary", "url": topic["url"],
                           "page": None, "text": part})
    return merge_small(chunks)


def sentences_to_lines(text):
    return re.sub(r"(?<=[.!?]) (?=[A-Z])", "\n", text)


def html_to_text(raw):
    raw = re.sub(r"(?is)<(script|style|nav|header|footer|noscript|svg)\b.*?</\1>", " ", raw)
    raw = re.sub(r"(?i)<(br|/p|/li|/h\d|/tr|/div)\b[^>]*>", "\n", raw)
    raw = re.sub(r"(?i)<li\b[^>]*>", "\n• ", raw)
    text = html.unescape(re.sub(r"<[^>]+>", " ", raw))
    lines = [re.sub(r"\s+", " ", l).strip() for l in text.split("\n")]
    return "\n".join(l for l in lines if l)


def yellowbook_chunks(folder):
    """Chapter pages saved from the browser (File > Save page as… 'HTML only' or 'Text'), one file per chapter."""
    chunks = []
    files = sorted(glob.glob(os.path.join(folder, "*.htm*")) + glob.glob(os.path.join(folder, "*.txt")))
    for f in files:
        raw = open(f, encoding="utf-8", errors="replace").read()
        url = SOURCES["yellowbook"]["url"]
        if f.lower().endswith(".txt"):
            text, title = raw, os.path.splitext(os.path.basename(f))[0]
            m = re.search(r"https://www\.cdc\.gov/yellow-book/\S+", raw)
            url = m.group(0) if m else url
        else:
            m = re.search(r'(?i)<link[^>]+rel="canonical"[^>]+href="([^"]+)"', raw) or \
                re.search(r"saved from url=\(\d+\)(\S+)", raw)
            url = m.group(1) if m else url
            m = re.search(r"(?is)<h1\b[^>]*>(.*?)</h1>", raw) or re.search(r"(?is)<title>(.*?)</title>", raw)
            title = re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", "", m.group(1)))).strip() if m else os.path.basename(f)
            text = html_to_text(raw)
        title = re.sub(r"\s*\|.*$", "", title)  # "Sun Exposure | Yellow Book | CDC"
        for part in split_long(text):
            if len(part) > 80:
                chunks.append({"source": "yellowbook", "title": title, "section": "", "url": url, "page": None,
                               "text": part})
    if not files:
        print("  (no Yellow Book files in", folder, ")")
    return chunks


# ---------------------------------------------------------------- embeddings ----------------------------------------

def embed_all(chunks, model, key, dims):
    url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:batchEmbedContents"
    batch = 50
    for start in range(0, len(chunks), batch):
        part = chunks[start:start + batch]
        body = {"requests": [{"model": "models/" + model, "taskType": "RETRIEVAL_DOCUMENT", "title": c["title"],
                              "outputDimensionality": dims,
                              "content": {"parts": [{"text": f"{c['title']} – {c['section']}\n{c['text']}"}]}}
                             for c in part]}
        for attempt in range(6):
            req = urllib.request.Request(url, data=json.dumps(body).encode(),
                                         headers={"x-goog-api-key": key, "Content-Type": "application/json"})
            try:
                answer = json.load(urllib.request.urlopen(req, timeout=120))
                break
            except urllib.error.HTTPError as e:
                if e.code in (429, 500, 503) and attempt < 5:
                    wait = 20 * (attempt + 1)
                    print(f"  Gemini answered {e.code}; waiting {wait} s (free tier limit)")
                    time.sleep(wait)
                    continue
                raise SystemExit(f"Gemini embedding failed: HTTP {e.code} {e.read()[:300]!r}")
        for c, e in zip(part, answer["embeddings"]):
            v = e["values"]
            n = math.sqrt(sum(x * x for x in v)) or 1.0
            c["vector"] = base64.b64encode(struct.pack(f"<{len(v)}f", *[x / n for x in v])).decode()
        print(f"  embedded {min(start + batch, len(chunks))}/{len(chunks)}")
        time.sleep(1.5)


def main():
    here = os.path.dirname(os.path.abspath(__file__))
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--ifrc", required=True)
    ap.add_argument("--medlineplus", required=True)
    ap.add_argument("--yellowbook")
    ap.add_argument("--model", default="gemini-embedding-001")
    ap.add_argument("--dims", type=int, default=768)
    ap.add_argument("--out", default=os.path.join(here, "..", "src", "main", "resources", "health-kb", "health-kb.json"))
    ap.add_argument("--no-embed", action="store_true")
    a = ap.parse_args()

    chunks = ifrc_chunks(a.ifrc)
    print(f"IFRC: {len(chunks)} chunks from {len(IFRC_TOPICS)} topics")
    ml = medlineplus_chunks(a.medlineplus)
    print(f"MedlinePlus: {len(ml)} chunks")
    chunks += ml
    used = ["ifrc", "medlineplus"]
    if a.yellowbook:
        yb = yellowbook_chunks(a.yellowbook)
        print(f"CDC Yellow Book: {len(yb)} chunks")
        chunks += yb
        if yb:
            used.append("yellowbook")
    for i, c in enumerate(chunks):
        c["id"] = f"{c['source']}-{i + 1}"

    if not a.no_embed:
        key = os.environ.get("GEMINI_API_KEY", "").strip()
        if not key:
            raise SystemExit("GEMINI_API_KEY is not set (load backend/.env first) – or use --no-embed.")
        embed_all(chunks, a.model, key, a.dims)

    kb = {
        "version": 1,
        "built": datetime.date.today().isoformat(),
        "embeddingModel": None if a.no_embed else a.model,
        "dimensions": None if a.no_embed else a.dims,
        "sources": {k: SOURCES[k] for k in used},
        "chunks": [{k: c[k] for k in ("id", "source", "title", "section", "url", "page", "text", "vector") if k in c}
                   for c in chunks],
    }
    os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
    with open(a.out, "w", encoding="utf-8") as f:
        json.dump(kb, f, ensure_ascii=False, separators=(",", ":"))
    print(f"wrote {a.out}: {len(chunks)} chunks, {os.path.getsize(a.out) // 1024} KB")


if __name__ == "__main__":
    main()
