"""Health chatbot knowledge base, step 1 (owner: Hagar): fetches MedlinePlus health-topic summaries (public domain,
U.S. National Library of Medicine) through the free MedlinePlus web service (max 85 requests per minute: one per second).
Then run build_health_kb.py.
Usage: python -I fetch_medlineplus.py OUT.json"""
import json, re, sys, time, html, urllib.parse, urllib.request
import xml.etree.ElementTree as ET

TOPICS = ["Sunburn", "Heat Illness", "Dehydration", "Traveler's Health", "Diarrhea", "Foodborne Illness",
          "Motion Sickness", "Jet Lag", "Insect Bites and Stings", "Animal Bites", "Bites and Stings",
          "Sprains and Strains", "Wounds and Injuries", "Burns", "Allergy", "Anaphylaxis", "Asthma",
          "Low Blood Sugar", "Fever", "Headache", "Sore Throat", "Common Cold", "Flu", "Cough",
          "Pink Eye", "Ear Infections", "Swimmer's Ear", "Nausea and Vomiting", "Abdominal Pain",
          "Chest Pain", "Stroke", "Heart Attack", "First Aid", "CPR", "Choking", "Head Injuries",
          "Fractures", "Back Pain", "Water Safety (Recreational)", "Drowning", "Food Safety",
          "Germs and Hygiene", "Sun Exposure", "Toothache", "Hives", "Fainting", "Dizziness and Vertigo",
          "Seizures", "Nosebleeds", "Blisters", "Skin Infections", "Cuts and Scratches", "Alcohol",
          "Panic Disorder", "Sleep Disorders", "Pregnancy", "Children's Health", "Older Adult Health",
          "Hypothermia", "Poisoning", "Medicines", "Eye Injuries", "Snakebites", "Altitude Sickness",
          "Decompression Sickness", "Diabetes", "High Blood Pressure", "Urinary Tract Infections",
          "Constipation", "Indigestion", "Rashes", "Fungal Infections", "Scuba Diving"]

out, seen = [], set()
for term in TOPICS:
    q = urllib.parse.urlencode({"db": "healthTopics", "term": term, "retmax": 1})
    try:
        data = urllib.request.urlopen("https://wsearch.nlm.nih.gov/ws/query?" + q, timeout=30).read()
    except Exception as e:
        print("FAIL", term, e); time.sleep(2); continue
    root = ET.fromstring(data)
    doc = root.find(".//document")
    if doc is None:
        print("none ", term); time.sleep(1); continue
    url = doc.get("url")
    f = {c.get("name"): c for c in doc.findall("content")}
    def text(name):
        c = f.get(name)
        return "" if c is None else re.sub(r"\s+", " ", re.sub(r"<[^>]+>", " ", html.unescape("".join(c.itertext())))).strip()
    title = text("title")
    if url in seen:
        print("dup  ", term, "->", title); time.sleep(1); continue
    seen.add(url)
    summary = text("FullSummary")
    print("ok   ", term, "->", title, len(summary))
    out.append({"term": term, "title": title, "url": url, "summary": summary})
    time.sleep(1.0)
json.dump(out, open(sys.argv[1], "w", encoding="utf-8"), ensure_ascii=False, indent=1)
print(len(out), "topics")
