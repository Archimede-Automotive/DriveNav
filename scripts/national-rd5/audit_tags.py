"""The v2 way schema stores highway separately from retained way tags.
Do not invent a class or override conflicting provenance."""
import json

def decode_tags(highway,raw):
    if not isinstance(highway,str) or not highway:
        raise ValueError("Missing stored highway")
    tags=json.loads(raw)
    if not isinstance(tags,dict) or any(not isinstance(k,str) or not isinstance(v,str) for k,v in tags.items()):
        raise ValueError("Invalid way tags")
    if "highway" in tags and tags["highway"]!=highway:
        raise ValueError("Conflicting highway")
    return {**tags,"highway":highway}
