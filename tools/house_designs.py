"""The houses his named proxies live in, as they were drawn: data/faceless/structure/house_*.nbt are baked from these.
Each is {(x,y,z): block}; y=0 is the first air layer over the ground, and the front faces south (+z)."""
import random, math
class H:
    def __init__(s, name, seed): s.b={}; s.name=name; s.r=random.Random(seed); s.seed=seed*7919
    def p(s,x,y,z,b):
        if b is None: s.b.pop((x,y,z),None)
        else: s.b[(x,y,z)]=b if isinstance(b,str) else b[min(len(b)-1,int(s.noise(x,y,z)*len(b)))]
    def noise(s,x,y,z):
        def h(a,b,c): return random.Random(a*73856093^b*19349663^c*83492791^s.seed).random()
        x,y,z=x/2.7,y/2.2,z/2.7; i,j,k=math.floor(x),math.floor(y),math.floor(z); f=[t*t*(3-2*t) for t in (x-i,y-j,z-k)]
        v=sum(h(i+a,j+b,k+c)*(f[0] if a else 1-f[0])*(f[1] if b else 1-f[1])*(f[2] if c else 1-f[2]) for a in (0,1) for b in (0,1) for c in (0,1))
        return min(.999,max(0,(v-.2)/.6*.9+s.r.random()*.1))
    def box(s,x0,y0,z0,x1,y1,z1,b):
        for x in range(min(x0,x1),max(x0,x1)+1):
            for y in range(min(y0,y1),max(y0,y1)+1):
                for z in range(min(z0,z1),max(z0,z1)+1): s.p(x,y,z,b)
    def ring(s,x0,y0,z0,x1,y1,z1,bx,bz=None):
        bz=bz or bx
        s.box(x0,y0,z0,x1,y1,z0,bx); s.box(x0,y0,z1,x1,y1,z1,bx); s.box(x0,y0,z0,x0,y1,z1,bz); s.box(x1,y0,z0,x1,y1,z1,bz)
    def door(s,x,y,z,kind,facing,hinge='left',open='false'):
        for h,dy in (('lower',0),('upper',1)): s.p(x,y+dy,z,f'{kind}_door[half={h},facing={facing},hinge={hinge},open={open}]')
    def bed(s,x,y,z,color,facing):
        dx,dz={'north':(0,-1),'south':(0,1),'east':(1,0),'west':(-1,0)}[facing]
        s.p(x,y,z,f'{color}_bed[part=foot,facing={facing}]'); s.p(x+dx,y,z+dz,f'{color}_bed[part=head,facing={facing}]')
    def st(s,x,y,z,kind,facing,half='bottom'): s.p(x,y,z,f'{kind}_stairs[facing={facing},half={half}]')

def gable(h,x0,x1,z0,z1,y,kind,slab,wall,ends,holes=0.0):
    """Roof with its ridge along x: eaves one out from z0/z1 at height y."""
    mid=(z0+z1)/2
    for x in range(x0-1,x1+2):
        i=0
        while z0-1+i<mid:
            for z,f in ((z0-1+i,'south'),(z1+1-i,'north')):
                if h.r.random()>=holes: h.st(x,y+i,z,kind,f)
            i+=1
        if z0-1+i==mid: h.p(x,y+i,int(mid),slab+'[type=bottom]')
    for x in ends:
        for z in range(z0,z1+1):
            top=y+1+min(z-z0,z1-z)
            for yy in range(y,top): h.p(x,yy,z,wall)

def cabin():
    h=H('cabin',3)
    h.box(0,0,0,12,0,8,['spruce_planks']*5+['dark_oak_planks']); h.ring(0,0,0,12,0,8,['cobblestone','cobblestone','mossy_cobblestone'])
    h.box(0,0,9,12,0,11,['spruce_planks']*4+['spruce_slab[type=top]']); h.st(6,0,12,'spruce','north'); h.st(5,0,12,'spruce','north')
    h.ring(0,1,0,12,3,8,'spruce_log[axis=x]','spruce_log[axis=z]')
    for x in (0,12):
        for z in (0,8): h.box(x,1,z,x,3,z,'dark_oak_log')
    h.box(8,1,1,8,3,7,'spruce_planks'); h.door(8,1,3,'spruce','east')
    gable(h,0,12,0,8,3,'dark_oak','dark_oak_slab','spruce_planks',(0,12))
    # porch
    for x in (0,4,8,12): h.box(x,1,11,x,2,11,'stripped_spruce_log')
    for x in range(-1,14):
        h.p(x,3,10,'dark_oak_slab[type=bottom]'); h.p(x,3,11,'dark_oak_slab[type=bottom]'); h.p(x,*((3,12,'dark_oak_slab[type=bottom]') if x in (5,6,7) else (2,12,'dark_oak_slab[type=top]'))) # (room to walk in under it)
    for x in (1,2,3,9,10,11): h.p(x,1,11,'spruce_fence')
    h.st(10,1,9,'spruce','north'); h.p(11,1,9,'barrel[facing=up]'); h.p(11,2,9,'lantern'); h.p(1,1,9,'spruce_log[axis=x]'); h.p(2,1,9,'spruce_log[axis=x]'); h.p(1,2,9,'spruce_log[axis=x]')
    # openings
    h.door(5,1,8,'spruce','north','right')
    for x in (2,3): h.p(x,2,8,'glass_pane')
    for x in (9,10): h.p(x,2,8,'glass_pane')
    for x in (3,5,10): h.p(x,2,0,'glass_pane')
    h.p(12,2,4,'glass_pane'); h.p(2,2,9,'spruce_trapdoor[facing=south,open=true,half=bottom]'); h.p(9,2,9,'spruce_trapdoor[facing=south,open=true,half=bottom]')
    h.p(12,5,4,'glass_pane'); h.p(0,6,4,'glass_pane')
    # hearth and chimney
    st=['cobblestone','cobblestone','stone_bricks','mossy_cobblestone']
    h.box(-1,0,3,-1,8,5,st); h.box(0,1,3,0,4,5,st); h.p(0,1,4,'campfire[facing=east]'); h.p(0,2,4,'stone_brick_stairs[facing=west,half=top]'); h.box(-1,9,4,-1,10,4,st); h.p(-1,9,3,None); h.p(1,0,4,'stone_bricks'); h.p(1,0,3,'stone_bricks'); h.p(1,0,5,'stone_bricks')
    # the big room: table for three, their jackets' chests, tapes on the shelf
    h.p(3,1,4,'dark_oak_slab[type=top]'); h.p(4,1,4,'dark_oak_slab[type=top]'); h.p(3,2,4,'candle[candles=2,lit=true]'); h.p(4,2,4,'flower_pot')
    h.st(3,1,3,'spruce','north'); h.st(3,1,5,'spruce','south'); h.st(5,1,4,'spruce','east')
    h.p(1,1,1,'smoker[facing=south]'); h.p(2,1,1,'crafting_table'); h.p(3,1,1,'barrel[facing=up]'); h.p(4,1,1,'water_cauldron[level=2]'); h.p(1,2,1,'spruce_slab[type=top]'); h.p(4,3,1,'spruce_slab[type=top]')
    h.p(6,1,1,'bookshelf'); h.p(7,1,1,'chiseled_bookshelf[facing=south,slot_0_occupied=true,slot_1_occupied=true,slot_3_occupied=true,slot_5_occupied=true]'); h.p(7,2,1,'bookshelf'); h.p(6,2,1,'black_candle[candles=3]')
    h.p(1,1,7,'chest[facing=north]'); h.p(2,1,7,'jukebox')
    for x,z in ((3,6),(4,6),(3,7),(4,7),(2,6),(5,6)): h.p(x,1,z,'gray_carpet')
    for y in range(1,5): h.p(7,y,5,'ladder[facing=west]')
    # beams, lantern; the loft over the bunk room
    h.box(4,4,1,4,4,7,'stripped_spruce_log[axis=z]'); h.p(4,3,4,'lantern[hanging=true]')
    h.box(8,4,1,11,4,7,'spruce_planks'); h.bed(10,5,4,'brown','east'); h.p(11,5,5,'chest[facing=west]'); h.p(11,5,3,'lantern'); h.p(10,5,3,'brown_carpet'); h.p(9,5,3,'brown_carpet'); h.p(10,5,5,'brown_carpet')
    # the bunk room
    h.bed(10,1,1,'orange','east'); h.bed(10,1,7,'yellow','east'); h.p(9,1,1,'barrel[facing=up]'); h.p(9,2,1,'candle[candles=1,lit=true]'); h.p(9,1,7,'chest[facing=north]'); h.p(11,1,4,'spruce_slab[type=top]'); h.p(11,2,4,'target'); h.p(10,3,4,'lantern[hanging=true]')
    return h

def clinic():
    h=H('clinic',5)
    wall=['white_concrete']*6+['calcite']*4+['diorite']*2
    base=['stone_bricks','cracked_stone_bricks','mossy_stone_bricks']
    for x in range(0,15):
        for z in range(0,10): h.p(x,0,z,'polished_diorite' if (x+z)%2 else 'polished_andesite')
    h.ring(0,0,0,14,0,9,base); h.ring(0,1,0,14,1,9,base); h.ring(0,2,0,14,4,9,wall)
    for x in (0,14):
        for z in (0,9): h.box(x,1,z,x,4,z,'stone_bricks')
    # flat roof with a parapet, some of it fallen in
    for x in range(1,14):
        for z in range(1,9):
            if (x-11)**2+(z-2.5)**2>3 or h.r.random()<.25: h.p(x,5,z,['deepslate_tiles','deepslate_tiles','cracked_deepslate_tiles','cobbled_deepslate'])
    h.ring(0,5,0,14,5,9,'polished_deepslate'); 
    for x in range(0,15):
        for z in (0,9):
            if h.r.random()<.8: h.p(x,6,z,'polished_deepslate_slab[type=bottom]')
    for z in range(0,10):
        for x in (0,14):
            if h.r.random()<.8: h.p(x,6,z,'polished_deepslate_slab[type=bottom]')
    # entrance, canopy and the cross over it
    h.door(7,1,9,'iron','north','left','true'); h.door(6,1,9,'iron','north','right','true')
    for x in (5,6,7,8): h.p(x,3,10,'polished_deepslate_slab[type=top]'); h.p(x,3,11,'polished_deepslate_slab[type=top]')
    for x in (5,8): h.box(x,0,11,x,2,11,'iron_bars')
    h.box(5,0,10,8,0,10,'stone_brick_slab[type=bottom]'); h.box(6,0,11,7,0,11,'stone_brick_slab[type=bottom]')
    for x,y in ((7,5),(7,6),(7,7),(6,6),(8,6)): h.p(x,y,10,'green_concrete')
    for x,y in ((6,5),(8,5),(6,7),(8,7)): h.p(x,y,10,'white_concrete')
    for y in (5,6,7): h.p(7,y,9,'polished_deepslate')
    # windows, some boarded
    for x in (2,3,11,12):
        h.p(x,2,9,'glass_pane'); h.p(x,3,9,'glass_pane')
    h.p(2,3,9,'dark_oak_trapdoor[facing=south,open=true,half=bottom]'); h.p(12,2,9,'dark_oak_trapdoor[facing=south,open=true,half=bottom]')
    for z in (3,6): h.p(0,3,z,'glass_pane'); h.p(0,2,z,'glass_pane')
    h.p(14,3,3,'glass_pane'); h.p(14,3,6,'glass_pane'); h.p(3,3,0,'glass_pane'); h.p(7,3,0,'glass_pane')
    # rooms: ward (west), front hall, operating room (east), dispensary (back middle)
    inner=['white_concrete']*4+['calcite']*2
    h.box(5,1,1,5,4,8,inner); h.box(9,1,1,9,4,8,inner); h.box(6,1,4,8,4,4,inner)
    h.p(5,1,6,None); h.p(5,2,6,None); h.door(9,1,7,'iron','east','left','true'); h.door(7,1,4,'birch','north')
    # the ward: four beds, curtains between them
    for z,c in ((1,'white'),(3,'white'),(5,'light_gray'),(8,'white')):
        h.bed(2,1,z,c,'west')
        if z!=1: h.p(1,1,z-1,'iron_bars'); h.p(1,2,z-1,'iron_bars'); h.p(2,1,z-1,'white_carpet') if z!=8 else h.p(1,1,6,'barrel[facing=up]')
    h.p(4,1,1,'chest[facing=south]'); h.p(4,1,8,'composter'); h.p(3,4,2,'lantern[hanging=true]'); h.p(3,4,6,'soul_lantern[hanging=true]')
    # front hall: desk, bell, chairs for waiting
    h.p(8,1,6,'quartz_slab[type=top]'); h.p(8,1,5,'quartz_slab[type=top]'); h.p(8,2,5,'lectern[facing=west]') ; h.p(8,2,5,'candle[candles=1,lit=true]'); h.p(8,2,6,'bell[attachment=floor,facing=north]')
    h.st(6,1,8,'quartz','west'); h.p(8,1,8,'potted_dead_bush') ; h.p(6,1,5,'skeleton_skull[rotation=12]'); h.p(7,4,6,'lantern[hanging=true]')
    # operating room: the table under its light, a drain, sinks, jars
    for x in (11,12): h.p(x,1,5,'smooth_quartz_slab[type=top]')
    h.p(11,1,5,'smooth_quartz_stairs[facing=west,half=top]'); h.p(12,1,5,'smooth_quartz_stairs[facing=east,half=top]'); h.p(12,2,5,'red_carpet')
    h.p(11,4,5,'chain'); h.p(11,3,5,'lantern[hanging=true]'); h.p(12,4,5,'chain'); h.p(12,3,5,'lantern[hanging=true]')
    for x,z in ((11,6),(12,4)): h.p(x,0,z,'red_terracotta')
    h.p(10,0,5,'iron_trapdoor[half=top]') ; h.p(13,1,8,'cauldron'); h.p(12,1,8,'water_cauldron[level=3]'); h.p(11,1,8,'smooth_quartz'); h.p(11,2,8,'brewing_stand'); h.p(13,1,7,'smooth_quartz'); h.p(13,2,7,'potted_wither_rose')
    h.p(13,1,1,'barrel[facing=up]'); h.p(12,1,1,'bookshelf'); h.p(11,1,1,'cracked_deepslate_tiles'); h.p(11,1,2,'deepslate_tile_slab[type=bottom]'); h.p(12,1,2,'cobbled_deepslate_slab[type=bottom]'); h.p(10,1,2,'iron_bars'); h.p(10,2,2,'iron_bars')
    # dispensary: her bed, bottles
    h.bed(6,1,2,'red','north'); h.p(8,1,1,'brewing_stand'); h.p(8,1,2,'chest[facing=west]'); h.p(7,1,1,'smooth_quartz'); h.p(7,2,1,'candle[candles=3,lit=true]'); h.p(8,1,3,'chiseled_bookshelf[facing=west,slot_1_occupied=true,slot_4_occupied=true]'); h.p(7,4,2,'lantern[hanging=true]')
    # what's grown over it
    for x,z,f in ((-1,2,'east'),(-1,5,'east'),(-1,7,'east'),(15,1,'west'),(15,7,'west')):
        for y in range(4,1,-1): h.p(x,y,z,f'vine[{f}=true]')
    for x in (1,10,13):
        for y in (4,3): h.p(x,y,10,'vine[north=true]')
    return h

def tent():
    h=H('tent',7); R=8; cx=cz=9
    def col(x,z):
        a=int((math.atan2(z-cz,x-cx)+math.pi)/(2*math.pi)*16+.5)%2
        return ['red_wool']*7+['nether_wart_block'] if a else ['white_wool']*7+['light_gray_wool']*2
    d=lambda x,z: math.hypot(x-cx,z-cz)
    for x in range(0,19):
        for z in range(0,19):
            r=d(x,z)
            if r<=R+.4: h.p(x,0,z,['coarse_dirt','coarse_dirt','podzol'] if r>4.5 or z>9 else 'dark_oak_planks')
            if R-.6<r<=R+.4: h.box(x,0,z,x,4,z,col(x,z))
            for y in range(4,13): # the roof: steep at the top, wide at the bottom
                R_=lambda q: (R+1.2)*max(0,1-(q-4)/9)**1.25+.4
                if R_(y+1)-1<r<=R_(y): h.p(x,y,z,col(x,z))
    for x in range(0,19):
        for z in range(0,19):
            if R+.4<d(x,z)<=R+1.6 and (x+z)%2: h.p(x,4,z,'red_wool' if (x//2+z//2)%2 else 'white_wool')
    # rips
    for x,y,z in ((3,7,8),(4,7,8),(3,6,8),(15,6,12),(14,7,12),(1,2,10),(1,1,10)): h.p(x,y,z,None)
    h.box(cx,1,cz,cx,13,cz,'stripped_dark_oak_log'); h.p(cx,14,cz,'dark_oak_fence'); h.p(cx,15,cz,'dark_oak_fence'); h.p(cx+1,15,cz,'red_wool'); h.p(cx+2,15,cz,'red_wool')
    # the way in
    h.box(8,1,16,10,3,18,None); h.p(8,0,17,'dark_oak_planks'); h.p(9,0,17,'dark_oak_planks'); h.p(10,0,17,'dark_oak_planks')
    for x in (7,11): h.box(x,0,18,x,4,18,'dark_oak_log'); h.p(x,5,18,'jack_o_lantern[facing=south]')
    h.box(8,4,18,10,4,18,'yellow_terracotta'); h.p(9,5,18,'red_terracotta')
    # the stage, its curtain and footlights
    for x in range(4,15):
        for z in range(2,7):
            if d(x,z)<R-.6: h.p(x,1,z,'dark_oak_planks' if z<6 else 'dark_oak_slab[type=bottom]')
    for x in (4,5,6,12,13,14):
        if d(x,4)<R-.6: h.box(x,2,4,x,4,4,['red_wool','red_wool','nether_wart_block'])
    h.box(4,5,4,14,5,4,'dark_oak_log[axis=x]')
    for x in range(5,14): h.p(x,4,4,'red_wool') if x not in (8,9,10) else None
    for x in (6,8,10,12): h.p(x,1,7,'candle[candles=3,lit=true]')
    # the puppets: heads on strings over the stage
    for x,k in ((7,'skeleton_skull[rotation=0]'),(9,'creeper_head[rotation=0]') ,(11,'zombie_head[rotation=0]')): h.p(x,4,5,'chain'); h.p(x,3,5,'chain'); h.p(x,2,5,k)
    # behind the curtain: beds and boxes
    h.bed(7,2,2,'magenta','west'); h.bed(11,2,2,'black','east'); h.p(9,2,2,'barrel[facing=up]'); h.p(9,3,2,'lantern'); h.p(9,2,3,'chest[facing=north]') if False else None
    # benches, a few turned over
    for z in (10,12,14):
        for x in (4,5,6,12,13,14):
            if d(x,z)<R-1 and h.r.random()<.85: h.st(x,1,z,'spruce','south')
    # sweets by the door, boxes that shouldn't be opened
    h.p(3,1,8,'red_glazed_terracotta'); h.p(3,2,8,'note_block'); h.p(15,1,8,'yellow_glazed_terracotta'); h.p(14,1,8,'purple_glazed_terracotta'); h.p(15,2,8,'jack_o_lantern[facing=west]')
    h.p(6,1,15,'barrel[facing=up]'); h.p(6,2,15,'cake'); h.p(12,1,15,'pink_glazed_terracotta')
    for a in range(0,16,2):
        x=cx+round(5.4*math.cos(a*math.pi/8)); z=cz+round(5.4*math.sin(a*math.pi/8))
        if z>7: h.p(x,5,z,'chain'); h.p(x,4,z,'lantern[hanging=true]')
    # the wagon beside it
    wx=21; wz=7
    for z in (wz,wz+5):
        for x in (wx,wx+4): h.p(x,0,z,'dark_oak_trapdoor[facing=%s,open=true]'%('west' if x==wx else 'east')) ; h.p(x+(1 if x==wx else -1),0,z,'dark_oak_fence')
    h.box(wx+1,1,wz-1,wx+3,1,wz+6,'dark_oak_planks'); h.ring(wx,1,wz-1,wx+4,1,wz+6,'dark_oak_planks')
    h.ring(wx,2,wz-1,wx+4,3,wz+6,['purple_terracotta','purple_terracotta','magenta_terracotta']); h.ring(wx,4,wz-1,wx+4,4,wz+6,'yellow_terracotta')
    for x in range(wx-1,wx+6):
        for z in range(wz-2,wz+8): h.p(x,5,z,'dark_oak_slab[type=bottom]') if x in (wx-1,wx+5) or z in (wz-2,wz+7) else h.p(x,5,z,'dark_oak_planks')
    h.box(wx+1,6,wz,wx+3,6,wz+5,'dark_oak_slab[type=bottom]')
    h.door(wx,2,wz+4,'dark_oak','east'); h.st(wx-1,1,wz+4,'dark_oak','east'); h.st(wx-2,0,wz+4,'dark_oak','east'); h.p(wx-1,0,wz+4,'dark_oak_planks')
    h.p(wx,3,wz+1,'yellow_stained_glass_pane'); h.p(wx+4,3,wz+1,'yellow_stained_glass_pane'); h.p(wx+4,3,wz+4,'yellow_stained_glass_pane')
    h.bed(wx+2,2,wz,'purple','west'); h.p(wx+3,2,wz,'chest[facing=west]'); h.p(wx+3,2,wz+5,'loom[facing=west]'); h.p(wx+3,2,wz+3,'spruce_slab[type=top]'); h.p(wx+3,3,wz+3,'skeleton_skull[rotation=4]'); h.p(wx+2,4,wz+3,'lantern[hanging=true]')
    return h

def burnt():
    h=H('burnt',11)
    char=['blackstone','coal_block','polished_basalt','blackstone','cobbled_deepslate','coal_block']; good=['oak_planks']*6+['spruce_planks']
    W,D=12,10
    def burn(x,y,z): return (x-5.2)*.30+(y-2)*.09+math.sin(x*1.9+z*2.3+y)*.16
    def put(x,y,z,b,keep=None):
        k=burn(x,y,z)
        if k>1.0+h.r.random()*.5 and y>0: return
        h.p(x,y,z,(keep or char) if k>.32 else b)
    for x in range(W+1):
        for z in range(D+1): put(x,0,z,['cobblestone','stone_bricks','mossy_cobblestone'] if x in (0,W) or z in (0,D) else good,['blackstone','polished_blackstone','coal_block','coarse_dirt'])
    for x in range(W+1):
        for z in range(D+1):
            edge=x in (0,W) or z in (0,D); post=(x in (0,6,W) and z in (0,D)) or (z==5 and x in (0,W))
            for y in range(1,9):
                if edge and y!=4: put(x,y,z,'oak_log' if post else good,['basalt','polished_basalt'] if post else None)
            if not (3<=x<=4 and 2<=z<=5): put(x,4,z,'oak_log' if post else 'oak_planks')
    # windows and the door
    for x,y,z in ((2,2,D),(3,2,D),(9,2,D),(10,2,D),(2,6,D),(4,6,D),(9,6,D),(0,2,3),(0,2,7),(0,6,3),(0,6,7),(3,2,0),(9,2,0),(3,6,0),(8,6,0)):
        h.p(x,y,z,'glass_pane' if x<5 and h.r.random()<.8 else None); h.p(x,y+1,z,None if x>=5 else 'glass_pane')
    h.door(6,1,D,'dark_oak','north','left','true'); h.st(6,0,D+1,'cobblestone','north')
    # roof: only over the side that didn't burn
    for x in range(-1,W+2):
        for i in range(0,6):
            for z,f in ((-1+i,'south'),(D+1-i,'north')):
                k=burn(x,8+i,z)
                if k<.75+h.r.random()*.25: h.st(x,8+i,z,'deepslate_tile' if k<.35 else 'polished_blackstone',f)
        if burn(x,14,5)<.7: h.p(x,14,5,'deepslate_tile_slab[type=bottom]')
    for z in range(1,D):
        for y in range(9,9+min(z,D-z)): h.p(0,y,z,good)
    for z in (2,8): h.box(7,9,z,8,9,z,'basalt[axis=x]') 
    # the stairs up
    for i in range(4): h.st(4,1+i,5-i,'oak','north')
    h.box(4,1,4,4,1,4,'oak_planks'); h.box(4,1,3,4,2,3,'oak_planks'); h.box(4,1,2,4,3,2,'oak_planks')
    # downstairs, west: what they still use. Firebrand's fire: on the bare floor, in the middle of what fell
    h.p(1,1,1,'furnace[facing=south,lit=true]'); h.p(2,1,1,'barrel[facing=up]'); h.p(1,1,8,'chest[facing=east]'); h.st(2,1,7,'oak','west'); h.p(1,2,1,'candle[candles=2,lit=true]'); h.p(3,1,8,'oak_slab[type=top]'); h.p(3,2,8,'lantern'); h.st(3,1,9,'oak','south') 
    for x,z in ((7,5),(9,5),(8,4),(8,6)): h.p(x,1,z,['polished_blackstone_slab[type=bottom]','blackstone_slab[type=bottom]'])
    h.p(8,0,5,'magma_block'); h.p(8,1,5,'campfire'); h.p(7,1,4,'blackstone_stairs[facing=south]'); h.p(10,1,7,'basalt[axis=x]'); h.p(9,1,7,'basalt[axis=x]'); h.p(6,1,3,'coal_block')
    for x,z in ((10,2),(11,3),(9,2),(10,8),(11,7)): h.p(x,1,z,['cobbled_deepslate_slab[type=bottom]','blackstone_slab[type=bottom]','coal_block','polished_basalt'])
    h.p(10,0,3,'magma_block'); h.p(9,0,8,'magma_block')
    h.p(6,3,7,'chain'); h.p(5,3,8,'chain'); h.p(5,2,8,'chain'); h.p(6,2,7,'chain')
    # upstairs: a bed each, a mirror with a cloth over it
    h.bed(1,5,2,'gray','north'); h.bed(1,5,8,'black','west') if False else h.bed(2,5,8,'black','west'); h.p(1,5,5,'chest[facing=east]'); h.p(1,5,3,'lantern'); h.p(4,5,8,'cauldron'); h.p(5,5,7,'gray_carpet'); h.p(4,5,7,'gray_carpet'); h.p(1,5,6,'bookshelf'); h.p(1,6,6,'candle[candles=3,lit=true]')
    # what's coming back up
    for x,z in ((13,3),(13,8),(12,11),(10,11)): h.p(x,0,z,['fern','dead_bush','dead_bush'])
    # nothing hangs in the air: whatever isn't joined to the rest has fallen
    seen=set(); todo=[k for k in h.b if k[1]==0]
    while todo:
        k=todo.pop()
        if k in seen: continue
        seen.add(k)
        for d in ((1,0,0),(-1,0,0),(0,1,0),(0,-1,0),(0,0,1),(0,0,-1)):
            n=(k[0]+d[0],k[1]+d[1],k[2]+d[2])
            if n in h.b: todo.append(n)
    h.b={k:v for k,v in h.b.items() if k in seen}
    return h

def house():
    h=H('house',13); W,D=14,10
    paint=['birch_planks']*7+['oak_planks']*2
    h.box(0,0,0,W,0,D,'dark_oak_planks'); h.ring(0,0,0,W,0,D,['bricks','bricks','cracked_stone_bricks'])
    h.ring(0,1,0,W,3,D,paint); h.ring(0,4,0,W,4,D,'stripped_dark_oak_log[axis=x]','stripped_dark_oak_log[axis=z]'); h.ring(0,5,0,W,7,D,paint)
    for x in (0,W):
        for z in (0,D): h.box(x,1,z,x,7,z,'stripped_dark_oak_log')
    h.box(1,4,1,W-1,4,D-1,'dark_oak_planks')
    gable(h,0,W,0,D,7,'deepslate_tile','deepslate_tile_slab',paint,(0,W),holes=.035)
    h.box(1,8,1,W-1,8,D-1,'spruce_planks')
    # porch along the front
    h.box(0,0,D+1,W,0,D+3,'spruce_planks'); h.st(7,0,D+4,'brick','north'); h.st(6,0,D+4,'brick','north'); h.st(8,0,D+4,'brick','north')
    for x in (0,4,10,W): h.box(x,1,D+3,x,2,D+3,'birch_fence'); h.p(x,3,D+3,'deepslate_tiles')
    for x in range(-1,W+2):
        for z,b in ((D+1,'deepslate_tile_slab[type=top]'),(D+2,'deepslate_tile_slab[type=top]'),(D+3,'deepslate_tile_slab[type=top]'),(D+4,'deepslate_tile_slab[type=top]')): h.p(x,3,z,b) if not (z==D+3 and x in (0,4,10,W)) else None
    for x in (1,2,3,11,12,13): h.p(x,1,D+3,'birch_fence')
    h.st(12,1,D+1,'spruce','north'); h.st(13,1,D+1,'spruce','north'); h.p(2,1,D+1,'carved_pumpkin[facing=south]'); h.p(7,2,D+2,'lantern[hanging=true]')
    # windows: the dark ones are painted over from inside
    for x in (2,3,11,12):
        for y in (2,6): h.p(x,y,D,'glass_pane')
    for x in (6,8): h.p(x,6,D,'black_stained_glass_pane')
    for x in (3,4,10): h.p(x,2,0,'glass_pane'); h.p(x,6,0,'glass_pane')
    for z in (3,7):
        for y in (2,6): h.p(0,y,z,'glass_pane'); h.p(W,y,z,'glass_pane')
    h.p(0,10,5,'glass_pane'); h.p(W,10,5,'glass_pane')
    for x,y in ((1,6),(4,6),(10,6),(13,6)): h.p(x,y,D+1,'black_wall_banner[facing=south]' if False else 'dark_oak_trapdoor[facing=south,open=true,half=bottom]')
    h.door(7,1,D,'dark_oak','north','right')
    # downstairs: hall with the stairs; sitting room west; kitchen east
    h.box(5,1,1,5,3,D-1,'birch_planks'); h.box(9,1,1,9,3,D-1,'birch_planks')
    for z in (7,8): h.p(5,1,z,None); h.p(5,2,z,None)
    h.p(9,1,7,None); h.p(9,2,7,None)
    for i in range(4): h.st(8,1+i,6-i,'dark_oak','north')
    for i in range(1,4): h.box(8,1,6-i,8,i,6-i,'dark_oak_planks')
    for z in range(3,7): h.p(8,4,z,None)
    h.st(8,4,3,'dark_oak','north')
    h.p(6,1,1,'chest[facing=south]'); h.p(7,1,1,'potted_dead_bush'); h.p(7,3,7,'lantern[hanging=true]'); h.box(7,1,2,7,1,9,'red_carpet'); h.p(6,1,4,'barrel[facing=up]')
    #   sitting room
    for z in (4,5,6): h.st(4,1,z,'red_nether_brick','east')
    h.p(1,1,4,'dark_oak_slab[type=top]'); h.p(1,1,5,'dark_oak_slab[type=top]'); h.p(1,1,6,'dark_oak_slab[type=top]'); h.p(1,2,5,'black_concrete'); h.p(1,2,4,'candle[candles=1,lit=true]')
    h.box(2,1,4,3,1,6,'gray_carpet'); h.p(1,1,1,'bookshelf'); h.p(2,1,1,'bookshelf'); h.p(1,2,1,'bookshelf'); h.p(4,1,1,'jukebox'); h.st(1,1,9,'red_nether_brick','south'); h.p(3,3,5,'lantern[hanging=true]'); h.p(4,1,9,'cobweb')
    #   kitchen: knives, a table laid for four
    h.p(13,1,1,'smoker[facing=south]'); h.p(12,1,1,'smooth_stone'); h.p(11,1,1,'water_cauldron[level=1]'); h.p(10,1,1,'smooth_stone'); h.p(12,2,1,'stone_pressure_plate'); h.p(13,1,2,'stonecutter[facing=west]'); h.p(10,2,1,'red_candle[candles=2,lit=true]')
    h.p(11,1,5,'birch_slab[type=top]'); h.p(12,1,5,'birch_slab[type=top]'); h.p(11,1,6,'birch_slab[type=top]'); h.p(12,1,6,'birch_slab[type=top]'); h.p(11,2,5,'candle[candles=3,lit=true]')
    h.st(11,1,4,'birch','north'); h.st(12,1,7,'birch','south'); h.st(13,1,6,'birch','east'); h.st(10,1,5,'birch','west'); h.p(12,3,5,'lantern[hanging=true]'); h.p(13,1,9,'barrel[facing=up]')
    # upstairs: a landing and four rooms, one for each of them
    h.box(5,5,1,5,7,D-1,'birch_planks'); h.box(9,5,1,9,7,D-1,'birch_planks'); h.box(1,5,5,4,7,5,'birch_planks'); h.box(10,5,5,13,7,5,'birch_planks')
    h.door(5,5,3,'dark_oak','west'); h.door(5,5,8,'spruce','west'); h.door(9,5,2,'birch','east') ; h.door(9,5,8,'iron','east','left','true')
    h.p(6,7,5,'lantern[hanging=true]'); h.p(6,5,9,'potted_wither_rose'); h.p(7,5,9,'chest[facing=north]')
    #   Jeff: black, a window he never shuts
    h.bed(1,5,2,'white','north'); h.p(2,5,1,'red_candle[candles=1,lit=true]'); h.p(4,5,1,'barrel[facing=up]'); h.p(3,5,4,'red_carpet'); h.p(2,5,3,'red_carpet'); h.p(4,5,4,'cobweb'); h.p(3,6,0,None)
    #   Liu: tidy; the desk
    h.bed(1,5,8,'green','south'); h.p(4,5,9,'dark_oak_slab[type=top]'); h.p(3,5,9,'dark_oak_slab[type=top]'); h.p(4,6,9,'lantern'); h.st(3,5,8,'spruce','north'); h.p(1,5,6,'bookshelf'); h.p(2,5,6,'chest[facing=south]')
    #   Nina: pink and purple, and his picture
    h.bed(13,5,2,'pink','north'); h.p(12,5,1,'purple_candle[candles=4,lit=true]'); h.p(10,5,4,'purple_carpet'); h.p(11,5,3,'pink_carpet'); h.p(11,5,4,'purple_carpet'); h.p(12,5,3,'pink_carpet'); h.p(10,5,1,'pink_glazed_terracotta'); h.p(13,5,4,'chest[facing=west]')
    #   Jane: black and white; an iron door
    for x in range(10,14):
        for z in range(6,10): h.p(x,5,z,'black_carpet' if (x+z)%2 else 'white_carpet')
    h.bed(13,5,8,'black','south'); h.p(10,5,9,'white_glazed_terracotta'); h.p(10,6,9,'white_candle[candles=2,lit=true]'); h.p(13,5,6,'anvil[facing=north]'); h.p(12,5,6,'target')
    # the attic: Clockwork's, among the clocks
    h.p(6,8,5,None); [h.p(6,y,5,'ladder[facing=east]') for y in (5,6,7,8)]; h.p(6,7,5,'ladder[facing=east]')
    h.bed(11,9,5,'lime','east'); h.p(11,9,4,'chest[facing=south]'); h.p(10,9,6,'lantern'); h.p(3,9,5,'barrel[facing=up]'); h.p(3,10,5,'redstone_lamp') ; h.p(2,9,4,'cobweb'); h.p(2,9,6,'chiseled_bookshelf[facing=east,slot_2_occupied=true]'); h.p(8,9,6,'gray_carpet'); h.p(8,9,5,'gray_carpet'); h.p(9,9,5,'gray_carpet')
    # chimney on the kitchen side
    h.box(W+1,0,2,W+1,13,3,['bricks','bricks','bricks','granite']); 
    return h

ALL=[cabin,clinic,tent,burnt,house]
if __name__=='__main__':
    for f in ALL:
        h=f(); ks=list(h.b); print(h.name,len(ks),[ (min(k[i] for k in ks),max(k[i] for k in ks)) for i in range(3)])
