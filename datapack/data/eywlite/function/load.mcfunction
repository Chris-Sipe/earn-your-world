scoreboard objectives add eyw dummy
scoreboard objectives add eyw.done dummy
scoreboard players set #two eyw 2
scoreboard players set #eight eyw 8
execute unless score #points eyw matches 0.. run scoreboard players set #points eyw 0
execute unless score #shown eyw matches -1.. run scoreboard players set #shown eyw -1
execute unless score #start eyw matches 1.. run scoreboard players set #start eyw 1
execute unless score #task eyw matches 0.. run scoreboard players set #task eyw 1
execute unless score #goal eyw matches 0.. run scoreboard players set #goal eyw 10
execute unless score #challenge eyw matches 0.. run scoreboard players set #challenge eyw 50
execute unless score #hidden eyw matches 0.. run scoreboard players set #hidden eyw 100
schedule function eywlite:check 1s replace
