# Each block earned pushes every edge out by one.
scoreboard players operation #side eyw = #points eyw
scoreboard players operation #side eyw *= #two eyw
scoreboard players operation #side eyw += #start eyw
scoreboard players operation #odd eyw = #side eyw
scoreboard players operation #odd eyw %= #two eyw
execute store result storage eywlite:state side int 1 run scoreboard players get #side eyw
function eywlite:apply with storage eywlite:state
execute if score #shown eyw matches 0.. run tellraw @a [{text:"The world is now ",color:"gold"},{score:{name:"#side",objective:"eyw"},color:"white"},{text:" x ",color:"white"},{score:{name:"#side",objective:"eyw"},color:"white"}]
scoreboard players operation #shown eyw = #points eyw
