execute store result score #cx eyw run data get entity @s Pos[0] 1
execute store result score #cz eyw run data get entity @s Pos[2] 1
scoreboard players operation #nx eyw = #cx eyw
scoreboard players operation #nx eyw /= #eight eyw
scoreboard players operation #nz eyw = #cz eyw
scoreboard players operation #nz eyw /= #eight eyw
execute store result storage eywlite:state cx int 1 run scoreboard players get #cx eyw
execute store result storage eywlite:state cz int 1 run scoreboard players get #cz eyw
execute store result storage eywlite:state nx int 1 run scoreboard players get #nx eyw
execute store result storage eywlite:state nz int 1 run scoreboard players get #nz eyw
execute align xz positioned ~0.5 ~ ~0.5 run tp @s ~ ~ ~
execute align xz run setworldspawn ~ ~ ~
gamerule respawn_radius 0
worldborder warning distance 0
execute in minecraft:the_nether run worldborder warning distance 0
scoreboard players set #ready eyw 1
