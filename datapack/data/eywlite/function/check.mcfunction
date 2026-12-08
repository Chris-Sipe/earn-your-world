schedule function eywlite:check 1s replace
# The first player to stand in the Overworld fixes the centre of the world.
execute unless score #ready eyw matches 1 as @a[gamemode=!spectator,limit=1,sort=arbitrary] at @s if dimension minecraft:overworld run function eywlite:setup
execute if score #ready eyw matches 1 run function eywlite:scan
execute if score #ready eyw matches 1 unless score #points eyw = #shown eyw run function eywlite:grow
