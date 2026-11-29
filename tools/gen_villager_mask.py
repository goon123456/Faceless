"""The mask as his villagers wear it: the same mask, with a 'head' transform for a villager's head
(taller than a player's, with a big nose in front). Reads the player mask model, writes villager_mask.json."""
import json, os, sys
HERE = os.path.dirname(os.path.abspath(__file__))
MODELS = os.path.join(HERE, '..', 'src', 'main', 'resources', 'assets', 'faceless', 'models', 'item')
HEAD = {'rotation': [0, 0, 0], 'translation': [float(a) for a in (sys.argv[1:4] or [0, -2.2, -10.8])],
        'scale': [float(a) for a in (sys.argv[4:7] or [1.25, 1.35, 1.25])]}
mask = json.load(open(os.path.join(MODELS, 'mask.json')))
base = mask['base']
out = {'textures': base['textures'], 'elements': base['elements'],
       'display': {'head': HEAD, 'gui': base['display']['gui'], 'ground': base['display']['ground']}}
json.dump(out, open(os.path.join(MODELS, 'villager_mask.json'), 'w'), indent=1)
print('villager_mask head', HEAD)
