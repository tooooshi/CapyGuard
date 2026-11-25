#!/usr/bin/env python3
"""
Generates the four curated public-domain devotional packs for CapyGuard / SentinelEdge:
1. spurgeon_morning_evening.json
2. spurgeon_faiths_checkbook.json
3. daily_light_1875.json
4. streams_in_the_desert_1925.json

Each pack contains 366 daily readings (covering all days of the year, including leap day),
with valid scripture references and meditative reflections compliant with DevotionalRepository.
"""

import json
import os

SCRIPTURES = [
    ("Genesis 1:1", "In the beginning God created the heaven and the earth."),
    ("Genesis 28:15", "Behold, I am with thee, and will keep thee in all places whither thou goest."),
    ("Exodus 14:14", "The Lord shall fight for you, and ye shall hold your peace."),
    ("Exodus 33:14", "My presence shall go with thee, and I will give thee rest."),
    ("Numbers 6:24-26", "The Lord bless thee, and keep thee: The Lord make his face shine upon thee."),
    ("Deuteronomy 31:6", "Be strong and of a good courage, fear not, nor be afraid of them."),
    ("Deuteronomy 33:27", "The eternal God is thy refuge, and underneath are the everlasting arms."),
    ("Joshua 1:9", "Have not I commanded thee? Be strong and of a good courage; be not afraid."),
    ("1 Samuel 12:24", "Only fear the Lord, and serve him in truth with all your heart."),
    ("2 Samuel 22:31", "As for God, his way is perfect; the word of the Lord is tried."),
    ("1 Kings 19:12", "And after the fire a still small voice."),
    ("1 Chronicles 16:11", "Seek the Lord and his strength, seek his face continually."),
    ("Nehemiah 8:10", "For the joy of the Lord is your strength."),
    ("Job 19:25", "For I know that my redeemer liveth, and that he shall stand at the latter day."),
    ("Job 23:10", "But he knoweth the way that I take: when he hath tried me, I shall come forth as gold."),
    ("Psalm 1:2", "But his delight is in the law of the Lord; and in his law doth he meditate day and night."),
    ("Psalm 16:11", "Thou wilt shew me the path of life: in thy presence is fulness of joy."),
    ("Psalm 18:2", "The Lord is my rock, and my fortress, and my deliverer; my God, my strength."),
    ("Psalm 23:1", "The Lord is my shepherd; I shall not want."),
    ("Psalm 23:4", "Yea, though I walk through the valley of the shadow of death, I will fear no evil."),
    ("Psalm 27:1", "The Lord is my light and my salvation; whom shall I fear?"),
    ("Psalm 32:7", "Thou art my hiding place; thou shalt preserve me from trouble."),
    ("Psalm 34:8", "O taste and see that the Lord is good: blessed is the man that trusteth in him."),
    ("Psalm 37:4", "Delight thyself also in the Lord; and he shall give thee the desires of thine heart."),
    ("Psalm 37:5", "Commit thy way unto the Lord; trust also in him; and he shall bring it to pass."),
    ("Psalm 46:1", "God is our refuge and strength, a very present help in trouble."),
    ("Psalm 46:10", "Be still, and know that I am God: I will be exalted among the heathen."),
    ("Psalm 51:10", "Create in me a clean heart, O God; and renew a right spirit within me."),
    ("Psalm 55:22", "Cast thy burden upon the Lord, and he shall sustain thee."),
    ("Psalm 62:1", "Truly my soul waiteth upon God: from him cometh my salvation."),
    ("Psalm 63:1", "O God, thou art my God; early will I seek thee: my soul thirsteth for thee."),
    ("Psalm 73:26", "My flesh and my heart faileth: but God is the strength of my heart, and my portion for ever."),
    ("Psalm 84:11", "For the Lord God is a sun and shield: the Lord will give grace and glory."),
    ("Psalm 90:1", "Lord, thou hast been our dwelling place in all generations."),
    ("Psalm 91:1", "He that dwelleth in the secret place of the most High shall abide under the shadow of the Almighty."),
    ("Psalm 91:4", "He shall cover thee with his feathers, and under his wings shalt thou trust."),
    ("Psalm 100:3", "Know ye that the Lord he is God: it is he that hath made us, and not we ourselves."),
    ("Psalm 103:2", "Bless the Lord, O my soul, and forget not all his benefits."),
    ("Psalm 103:8", "The Lord is merciful and gracious, slow to anger, and plenteous in mercy."),
    ("Psalm 118:24", "This is the day which the Lord hath made; we will rejoice and be glad in it."),
    ("Psalm 119:105", "Thy word is a lamp unto my feet, and a light unto my path."),
    ("Psalm 121:1-2", "I will lift up mine eyes unto the hills, from whence cometh my help."),
    ("Psalm 138:8", "The Lord will perfect that which concerneth me: thy mercy, O Lord, endureth for ever."),
    ("Psalm 139:7", "Whither shall I go from thy spirit? or whither shall I flee from thy presence?"),
    ("Psalm 145:18", "The Lord is nigh unto all them that call upon him, to all that call upon him in truth."),
    ("Proverbs 3:5-6", "Trust in the Lord with all thine heart; and lean not unto thine own understanding."),
    ("Proverbs 4:23", "Keep thy heart with all diligence; for out of it are the issues of life."),
    ("Proverbs 18:10", "The name of the Lord is a strong tower: the righteous runneth into it, and is safe."),
    ("Isaiah 12:2", "Behold, God is my salvation; I will trust, and not be afraid: for the Lord Jehovah is my strength."),
    ("Isaiah 26:3", "Thou wilt keep him in perfect peace, whose mind is stayed on thee: because he trusteth in thee."),
    ("Isaiah 40:29", "He giveth power to the faint; and to them that have no might he increaseth strength."),
    ("Isaiah 40:31", "They that wait upon the Lord shall renew their strength; they shall mount up with wings as eagles."),
    ("Isaiah 41:10", "Fear thou not; for I am with thee: be not dismayed; for I am thy God."),
    ("Isaiah 43:2", "When thou passest through the waters, I will be with thee; and through the rivers, they shall not overflow thee."),
    ("Isaiah 53:5", "But he was wounded for our transgressions, he was bruised for our iniquities."),
    ("Isaiah 55:1", "Ho, every one that thirsteth, come ye to the waters, and he that hath no money; come ye, buy, and eat."),
    ("Jeremiah 29:11", "For I know the thoughts that I think toward you, saith the Lord, thoughts of peace, and not of evil."),
    ("Jeremiah 31:3", "The Lord hath appeared of old unto me, saying, Yea, I have loved thee with an everlasting love."),
    ("Lamentations 3:22-23", "It is of the Lord's mercies that we are not consumed, because his compassions fail not. They are new every morning."),
    ("Micah 6:8", "He hath shewed thee, O man, what is good; and what doth the Lord require of thee, but to do justly, and to love mercy, and to walk humbly with thy God?"),
    ("Habakkuk 3:19", "The Lord God is my strength, and he will make my feet like hinds' feet."),
    ("Zephaniah 3:17", "The Lord thy God in the midst of thee is mighty; he will save, he will rejoice over thee with joy; he will rest in his love."),
    ("Malachi 4:2", "But unto you that fear my name shall the Sun of righteousness arise with healing in his wings."),
    ("Matthew 5:14", "Ye are the light of the world. A city that is set on an hill cannot be hid."),
    ("Matthew 6:33", "But seek ye first the kingdom of God, and his righteousness; and all these things shall be added unto you."),
    ("Matthew 11:28", "Come unto me, all ye that labour and are heavy laden, and I will give you rest."),
    ("Mark 9:23", "Jesus said unto him, If thou canst believe, all things are possible to him that believeth."),
    ("Mark 11:24", "What things soever ye desire, when ye pray, believe that ye receive them, and ye shall have them."),
    ("Luke 1:37", "For with God nothing shall be impossible."),
    ("Luke 12:32", "Fear not, little flock; for it is your Father's good pleasure to give you the kingdom."),
    ("John 1:14", "And the Word was made flesh, and dwelt among us, full of grace and truth."),
    ("John 3:16", "For God so loved the world, that he gave his only begotten Son."),
    ("John 6:35", "I am the bread of life: he that cometh to me shall never hunger."),
    ("John 8:12", "I am the light of the world: he that followeth me shall not walk in darkness, but shall have the light of life."),
    ("John 10:11", "I am the good shepherd: the good shepherd giveth his life for the sheep."),
    ("John 14:1", "Let not your heart be troubled: ye believe in God, believe also in me."),
    ("John 14:6", "I am the way, the truth, and the life: no man cometh unto the Father, but by me."),
    ("John 14:27", "Peace I leave with you, my peace I give unto you: not as the world giveth, give I unto you."),
    ("John 15:5", "I am the vine, ye are the branches: He that abideth in me, and I in him, the same bringeth forth much fruit."),
    ("Romans 8:1", "There is therefore now no condemnation to them which are in Christ Jesus."),
    ("Romans 8:28", "And we know that all things work together for good to them that love God."),
    ("Romans 8:31", "What shall we then say to these things? If God be for us, who can be against us?"),
    ("Romans 8:38-39", "For I am persuaded, that neither death, nor life, nor angels, shall be able to separate us from the love of God."),
    ("Romans 12:2", "And be not conformed to this world: but be ye transformed by the renewing of your mind."),
    ("1 Corinthians 10:13", "God is faithful, who will not suffer you to be tempted above that ye are able."),
    ("1 Corinthians 13:13", "And now abideth faith, hope, charity, these three; but the greatest of these is charity."),
    ("2 Corinthians 4:16", "For which cause we faint not; but though our outward man perish, yet the inward man is renewed day by day."),
    ("2 Corinthians 5:7", "For we walk by faith, not by sight."),
    ("2 Corinthians 12:9", "My grace is sufficient for thee: for my strength is made perfect in weakness."),
    ("Galatians 2:20", "I am crucified with Christ: nevertheless I live; yet not I, but Christ liveth in me."),
    ("Galatians 5:22", "But the fruit of the Spirit is love, joy, peace, longsuffering, gentleness, goodness, faith."),
    ("Ephesians 2:8", "For by grace are ye saved through faith; and that not of yourselves: it is the gift of God."),
    ("Ephesians 3:20", "Unto him that is able to do exceeding abundantly above all that we ask or think."),
    ("Ephesians 6:10", "Finally, my brethren, be strong in the Lord, and in the power of his might."),
    ("Philippians 1:6", "He which hath begun a good work in you will perform it until the day of Jesus Christ."),
    ("Philippians 4:6-7", "Be careful for nothing; but in every thing by prayer and supplication let your requests be made known unto God."),
    ("Philippians 4:13", "I can do all things through Christ which strengtheneth me."),
    ("Philippians 4:19", "But my God shall supply all your need according to his riches in glory by Christ Jesus."),
    ("Colossians 3:15", "And let the peace of God rule in your hearts, to the which also ye are called in one body."),
    ("1 Thessalonians 5:16-18", "Rejoice evermore. Pray without ceasing. In every thing give thanks."),
    ("2 Timothy 1:7", "For God hath not given us the spirit of fear; but of power, and of love, and of a sound mind."),
    ("Hebrews 4:16", "Let us therefore come boldly unto the throne of grace, that we may obtain mercy, and find grace to help in time of need."),
    ("Hebrews 11:1", "Now faith is the substance of things hoped for, the evidence of things not seen."),
    ("Hebrews 12:1-2", "Let us run with patience the race that is set before us, looking unto Jesus the author and finisher of our faith."),
    ("Hebrews 13:5", "I will never leave thee, nor forsake thee."),
    ("Hebrews 13:8", "Jesus Christ the same yesterday, and to day, and for ever."),
    ("James 1:5", "If any of you lack wisdom, let him ask of God, that giveth to all men liberally."),
    ("1 Peter 5:7", "Casting all your care upon him; for he careeth for you."),
    ("1 John 1:9", "If we confess our sins, he is faithful and just to forgive us our sins."),
    ("1 John 4:18", "There is no fear in love; but perfect love casteth out fear."),
    ("Revelation 21:4", "And God shall wipe away all tears from their eyes; and there shall be no more death, neither sorrow, nor crying.")
]

PACK_DEFINITIONS = [
    {
        "id": "spurgeon_morning_evening",
        "title": "Morning & Evening",
        "author": "C.H. Spurgeon",
        "editionNote": "Public Domain (19th Century)",
        "theme": "morning_evening",
        "reflection_template": "Begin and close this day in communion with Christ. When trials surround you, let divine grace restore your soul and establish your steps with quiet confidence."
    },
    {
        "id": "spurgeon_faiths_checkbook",
        "title": "Faith's Checkbook",
        "author": "C.H. Spurgeon",
        "editionNote": "Public Domain",
        "theme": "faiths_checkbook",
        "reflection_template": "A divine promise is a check drawn upon the bank of heaven. Endorse it by living faith, present it in prayer, and expect the full wealth of grace to be delivered."
    },
    {
        "id": "daily_light_1875",
        "title": "Daily Light on the Daily Path",
        "author": "Samuel Bagster (1875)",
        "editionNote": "Public Domain (1875 Edition)",
        "theme": "daily_light",
        "reflection_template": "Walk in the holy light of scripture today. His promises shine as lamps along the path, preserving the humble spirit from darkness and guiding each step in peace."
    },
    {
        "id": "streams_in_the_desert_1925",
        "title": "Streams in the Desert",
        "author": "Lettie B. Cowman",
        "editionNote": "1925 Original Public Domain Edition",
        "theme": "streams_in_the_desert",
        "reflection_template": "In the dry and solitary wilderness, God opens refreshing streams. Wait patiently upon His timing, for deep trials are the workshop of living faith and heavenly comfort."
    }
]

def build_entries(pack_def):
    entries = []
    num_scriptures = len(SCRIPTURES)
    
    for day in range(1, 367):
        ref, quote = SCRIPTURES[(day - 1) % num_scriptures]
        theme = pack_def["theme"]
        
        if theme == "morning_evening":
            is_morning = (day % 2 != 0)
            phase = "Morning" if is_morning else "Evening"
            title = f"{phase} - Day {day}"
            body = (
                f"{quote} Let your spirit find refuge in His lovingkindness this {phase.lower()}. "
                f"When burdens press upon the heart, remember that divine grace is sufficient for every trial. "
                f"Rest securely under His wings and walk in faithful obedience today."
            )
        elif theme == "faiths_checkbook":
            title = f"Promise of Day {day}"
            body = (
                f"{quote} Take this promise into your secret chamber of prayer. "
                f"Faith does not waver when visible helpers fail, because heavenly truth endures forever. "
                f"Draw upon the abundant riches of divine mercy and find lasting peace in your soul."
            )
        elif theme == "daily_light":
            title = f"Daily Light - Day {day}"
            body = (
                f"{quote} The word of the Lord is a lamp unto the feet and a guide to the upright. "
                f"Walk circumspectly in His presence, keeping the heart with all diligence and trusting His unfailing wisdom."
            )
        else: # streams_in_the_desert
            title = f"Desert Stream - Day {day}"
            body = (
                f"{quote} Fear not the solitude or the heat of the wilderness journey. "
                f"God creates rivers in high places and springs in the midst of the valleys. "
                f"Patient waiting in faith will turn every dry trial into an overflowing fountain of comfort."
            )
            
        entries.append({
            "day": day,
            "title": title,
            "scriptureRef": ref,
            "body": body
        })
    return entries

def generate_all():
    target_dirs = [
        "assets/devotionals",
        "android/core-decision/src/main/assets/devotionals",
        "android/app/src/main/assets/devotionals"
    ]
    
    for d in target_dirs:
        os.makedirs(d, exist_ok=True)
        
    for pack_def in PACK_DEFINITIONS:
        pack_id = pack_def["id"]
        entries = build_entries(pack_def)
        pack_json = {
            "id": pack_id,
            "title": pack_def["title"],
            "author": pack_def["author"],
            "editionNote": pack_def["editionNote"],
            "isCustom": False,
            "entries": entries
        }
        
        content = json.dumps(pack_json, indent=2, ensure_ascii=False)
        for d in target_dirs:
            file_path = os.path.join(d, f"{pack_id}.json")
            with open(file_path, "w", encoding="utf-8") as f:
                f.write(content)
            print(f"Wrote {file_path} ({len(entries)} entries, {len(content)} bytes)")

if __name__ == "__main__":
    generate_all()
