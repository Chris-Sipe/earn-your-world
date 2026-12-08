$execute if score #odd eyw matches 1 in minecraft:overworld positioned $(cx) 0 $(cz) align xz positioned ~0.5 ~ ~0.5 run worldborder center ~ ~
$execute if score #odd eyw matches 0 in minecraft:overworld positioned $(cx) 0 $(cz) align xz run worldborder center ~ ~
$execute in minecraft:overworld run worldborder set $(side) 1s
$execute if score #odd eyw matches 1 in minecraft:the_nether positioned $(nx) 0 $(nz) align xz positioned ~0.5 ~ ~0.5 run worldborder center ~ ~
$execute if score #odd eyw matches 0 in minecraft:the_nether positioned $(nx) 0 $(nz) align xz run worldborder center ~ ~
$execute in minecraft:the_nether run worldborder set $(side) 1s
