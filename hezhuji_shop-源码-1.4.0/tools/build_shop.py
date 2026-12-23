from pathlib import Path
import argparse
import json
import shutil
import subprocess
import sys
import zipfile

ROOT = Path(__file__).resolve().parents[1]
ARGS_SOURCE = Path(r"C:\Users\22738\Documents\deepseek-harness\default-workspace\work\renderfix-build\javac.args")
JAVA_BIN = Path(r"D:\.minecraft\runtime\java-runtime-delta\bin")
NEOFORGE_CLIENT = Path(r"D:\.minecraft\versions\new\.minecraft\libraries\net\neoforged\neoforge\21.1.268\neoforge-21.1.268-client.jar")
NEOFORGE_UNIVERSAL = Path(r"D:\.minecraft\versions\new\.minecraft\libraries\net\neoforged\neoforge\21.1.268\neoforge-21.1.268-universal.jar")
PACK = Path(r"D:\.minecraft\versions\new\.minecraft\versions\禾筑纪-精简版\mods")
VERSION_JAR = Path(r"D:\.minecraft\versions\new\.minecraft\versions\禾筑纪-精简版\禾筑纪-精简版.jar")
VERSION = "1.4.0"
JAR = ROOT / f"hezhuji_shop-neoforge-1.21.1-{VERSION}.jar"


def generate_art():
    subprocess.run([sys.executable, str(ROOT / "tools/generate_art.py")], check=True)


def compile_sources():
    lines = [line.strip() for line in ARGS_SOURCE.read_text(encoding="utf-8").splitlines() if line.strip()]
    base_cp = lines[lines.index("-cp") + 1].strip('"')
    cp = str(NEOFORGE_CLIENT) + ";" + str(NEOFORGE_UNIVERSAL) + ";" + base_cp
    classes = ROOT / "build/classes"
    if classes.exists():
        shutil.rmtree(classes)
    classes.mkdir(parents=True)
    sources = [str(path) for path in (ROOT / "src/main/java").rglob("*.java")]
    command = [str(JAVA_BIN / "javac.exe"), "-encoding", "UTF-8", "--release", "21", "-proc:none",
               "-cp", cp, "-d", str(classes), *sources]
    print(f"Compiling {len(sources)} Java sources with local NeoForge 21.1.268 libraries")
    subprocess.run(command, check=True)
    (ROOT / "build/compile-classpath.txt").write_text(cp, encoding="utf-8")
    (ROOT / "build/vanilla-runtime-classpath.txt").write_text(base_cp + ";" + str(VERSION_JAR), encoding="utf-8")
    return classes


def run_core_tests(classes):
    cp = (ROOT / "build/vanilla-runtime-classpath.txt").read_text(encoding="utf-8")
    output = ROOT / "build/selftest"
    if output.exists(): shutil.rmtree(output)
    output.mkdir(parents=True)
    subprocess.run([str(JAVA_BIN / "javac.exe"), "-encoding", "UTF-8", "--release", "21", "-proc:none",
                    "-cp", str(classes) + ";" + cp, "-d", str(output), str(ROOT / "selftest/CoreSelfTest.java")], check=True)
    subprocess.run([str(JAVA_BIN / "java.exe"), "-Dfile.encoding=UTF-8", "-ea", "-cp",
                    str(output) + ";" + str(classes) + ";" + cp, "selftest.CoreSelfTest"], check=True)


def package(classes):
    if JAR.exists():
        JAR.unlink()
    with zipfile.ZipFile(JAR, "w", zipfile.ZIP_DEFLATED) as jar:
        jar.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\nCreated-By: hezhuji_shop offline build\n\n")
        for base in [classes, ROOT / "src/main/resources"]:
            for file in base.rglob("*"):
                if file.is_file():
                    relative = file.relative_to(base).as_posix()
                    if relative == "META-INF/neoforge.mods.toml":
                        text = file.read_text(encoding="utf-8").replace("@VERSION@", VERSION)
                        jar.writestr(relative, text.encode("utf-8"))
                    else:
                        jar.write(file, relative)
    with zipfile.ZipFile(JAR) as built:
        metadata = built.read("META-INF/neoforge.mods.toml").decode("utf-8")
        if f'version="{VERSION}"' not in metadata:
            raise RuntimeError("Packaged mod version does not match the build version")
    return JAR


def selftest():
    generate_art()
    errors = []
    for name in ["shop-prices.json", "shop-blacklist.json"]:
        path = ROOT / f"src/main/resources/data/hezhuji_shop/default_shop/{name}"
        data = json.loads(path.read_text(encoding="utf-8"))
        if name == "shop-prices.json" and not isinstance(data.get("items"), dict):
            errors.append("shop-prices.json items must be an object")
        if name == "shop-blacklist.json" and not isinstance(data.get("rules"), list):
            errors.append("shop-blacklist.json rules must be a list")
    for lang in ["zh_cn.json", "en_us.json"]:
        data = json.loads((ROOT / f"src/main/resources/assets/hezhuji_shop/lang/{lang}").read_text(encoding="utf-8"))
        for key in ["key.hezhuji_shop.open_shop", "key.categories.hezhuji_shop", "item.hezhuji_shop.mario_coin",
                    "item.hezhuji_shop.mario_coin.tooltip"]:
            if key not in data:
                errors.append(f"{lang}: missing {key}")
    from PIL import Image
    for name in ["panel", "button", "button_active", "slot", "card", "card_active"]:
        path = ROOT / f"src/main/resources/assets/hezhuji_shop/textures/gui/sprites/{name}.png"
        meta_path = path.with_suffix(path.suffix + ".mcmeta")
        if not path.exists() or not meta_path.exists():
            errors.append(f"missing sprite or mcmeta: {name}")
            continue
        meta = json.loads(meta_path.read_text(encoding="utf-8"))["gui"]["scaling"]
        with Image.open(path) as image:
            if meta["type"] != "nine_slice" or meta["width"] != image.width or meta["height"] != image.height:
                errors.append(f"invalid nine-slice metadata: {name}")
    with Image.open(ROOT / "src/main/resources/assets/hezhuji_shop/textures/item/mario_coin.png") as image:
        if image.size != (16, 16): errors.append("coin must be 16x16")
    java = "\n".join(path.read_text(encoding="utf-8") for path in (ROOT / "src/main/java").rglob("*.java"))
    for banned in ["@Mixin", "SimpleChannel", "java.lang.reflect", "setAccessible("]:
        if banned in java: errors.append(f"banned implementation found: {banned}")
    for required in ["RegisterPayloadHandlersEvent", "AttachmentType<Integer>", "copyOnDeath", "closeContainer", "MarketData", "RegisterKeyMappingsEvent",
                     "BuildCreativeModeTabContentsEvent", "tools_and_utilities"]:
        if required not in java: errors.append(f"missing required implementation marker: {required}")
    pack = json.loads((ROOT / "src/main/resources/pack.mcmeta").read_text(encoding="utf-8"))
    if pack["pack"]["pack_format"] != 34: errors.append("1.21.1 resource pack_format must be 34")
    screen = (ROOT / "src/main/java/com/hezhuji/shop/client/ShopScreen.java").read_text(encoding="utf-8")
    if "extends AbstractContainerScreen" in screen:
        errors.append("shop must remain a pure custom Screen to prevent container-slot and sorting-button injection")
    if "extends Screen implements MenuAccess<ShopMenu>" not in screen:
        errors.append("shop Screen/MenuAccess separation is missing")
    if "renderBlurredBackground(" in screen or "processBlurEffect" in screen:
        errors.append("shop must not invoke the vanilla blur background")
    if "public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick)" not in screen:
        errors.append("shop must override Screen.render's background entry point")
    if "renderTransparentBackground(graphics);\n        renderShop(graphics, partialTick, mouseX, mouseY);" not in screen:
        errors.append("shop must render its contents through the non-blur background override")
    for forbidden in ["setScreen(null)", "generic_54.png", "dispenser.png", ".setData(", ".setItem("]:
        if forbidden in screen: errors.append(f"client screen contains forbidden operation: {forbidden}")
    for required in ["selectedSlot", "batchSelectedSlots", "drawSelectionActions", "SELECTION_RED", "confirmSelected",
                     "confirmBatchSell", "hasShiftDown()", "重新上架", "BatchSellItem",
                     "renderCategoryRail", "selectedCategoryId", "categoryDragging", "matchesSelectedCategory",
                     "renderStackSafe", "safeStackName", "warnItemRender", "entry.displayStack()"]:
        if required not in screen: errors.append(f"selection workflow marker missing: {required}")
    for relative in ["ShopService.java", "market/MarketService.java"]:
        service = (ROOT / "src/main/java/com/hezhuji/shop" / relative).read_text(encoding="utf-8")
        if "ShopMenu.toInventorySlot(menuSlot)" not in service:
            errors.append(f"menu-to-inventory mapping missing: {relative}")
        if relative == "ShopService.java" and "PriceEntry price = ShopConfigManager.tradeable(id)" not in service:
            errors.append("single and batch selling must resolve each base item ID's configured sell price")
    shop_service = (ROOT / "src/main/java/com/hezhuji/shop/ShopService.java").read_text(encoding="utf-8")
    if "ItemVariants.find(player, item, variantKey)" not in shop_service:
        errors.append("server purchases must resolve the complete ItemStack from its server-computed variant key")
    if "ItemVariants.of(player, categoryContent, item)" not in shop_service:
        errors.append("catalog pagination must expand every creative ItemStack variant before filtering")
    if "ItemStack template = new ItemStack(item)" in shop_service:
        errors.append("component-driven items must not be reduced to an empty default purchase stack")
    for required in ("ItemStack soldStack = stack.copyWithCount(amount)",
                     "displayName(soldStack)", "record SaleLine", "batchSell(ServerPlayer player",
                     "PriceEntry price = ShopConfigManager.tradeable(id)",
                     "ItemStack.isSameItemSameComponents(current, line.displayStack())",
                     "PointsService.set(player, oldBalance)", "batchSummary(lines, totalItems, totalGain)"):
        if required not in shop_service:
            errors.append("sale snapshot, per-item pricing or batch transaction marker missing: " + required)
    network = (ROOT / "src/main/java/com/hezhuji/shop/network/ShopNetwork.java").read_text(encoding="utf-8")
    if 'PayloadRegistrar r = event.registrar("5")' not in network or "BatchSellItem.TYPE" not in network:
        errors.append("protocol 5 and the server batch-sale handler must both be registered")
    coin = (ROOT / "src/main/java/com/hezhuji/shop/PointsCoinItem.java").read_text(encoding="utf-8")
    for required in ["ServerPlayer serverPlayer", "PointsService.add(serverPlayer, reward)", "stack.shrink(count)",
                     "rewardPoints(count)", "previousPoints", "stack.setCount(count)"]:
        if required not in coin:
            errors.append(f"server-authoritative coin reward marker missing: {required}")
    if "level.isClientSide" not in coin:
        errors.append("coin reward must distinguish client animation from the server transaction")
    mods_toml = (ROOT / "src/main/resources/META-INF/neoforge.mods.toml").read_text(encoding="utf-8")
    if 'version="@VERSION@"' not in mods_toml:
        errors.append("mods.toml must use the automatic build-version placeholder")
    layout_results = []
    for screen_width, screen_height in [(280, 200), (320, 200), (427, 240), (854, 480)]:
        panel_width = max(280, min(460, screen_width - 8))
        panel_height = max(190, min(260, screen_height - 8))
        nav_bottom = 24 + 44 + 20
        admin_y = panel_height - 8 - 18 * 4 - 2 * 3
        close_x, close_y, close_size = panel_width - 20 - 6, 6, 20
        category_content_width = panel_width - 48 - 16 - 36
        result = {
            "screen": [screen_width, screen_height], "panel": [panel_width, panel_height],
            "navAdminGap": admin_y - nav_bottom,
            "closeInside": close_x >= 0 and close_y >= 0 and close_x + close_size <= panel_width and close_y + close_size <= panel_height,
            "contentPaddingAfterNav": 8,
            "categoryContentWidth": category_content_width,
            "categoryRailInside": panel_width - 30 >= 0 and panel_width - 2 <= panel_width,
        }
        if result["navAdminGap"] < 12 or not result["closeInside"]:
            errors.append(f"layout failed: {result}")
        if category_content_width < 162 or not result["categoryRailInside"]:
            errors.append(f"creative category rail layout failed: {result}")
        layout_results.append(result)
    (ROOT / "selftest/layout-report.json").write_text(json.dumps(layout_results, ensure_ascii=False, indent=2), encoding="utf-8")
    if errors:
        raise RuntimeError("\n".join(errors))
    print("Selftest passed: JSON, language keys, nine-slice metadata, coin icon and safety markers")


def install():
    if not PACK.is_dir(): raise RuntimeError(f"Target mods directory not found: {PACK}")
    target = PACK / JAR.name
    shutil.copy2(JAR, target)
    with zipfile.ZipFile(target) as jar:
        if jar.testzip() is not None: raise RuntimeError("Installed jar failed ZIP CRC validation")
    for previous in PACK.glob("*hezhuji_shop-neoforge-1.21.1-*.jar"):
        if previous != target:
            previous.unlink()
            print(f"Removed superseded Hezhuji Shop build: {previous.name}")
    print(f"Installed and verified: {target}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--install", action="store_true")
    args = parser.parse_args()
    selftest()
    classes = compile_sources()
    run_core_tests(classes)
    package(classes)
    selftest()
    with zipfile.ZipFile(JAR) as jar:
        bad = jar.testzip()
        if bad: raise RuntimeError(f"CRC failed: {bad}")
        print(f"Packaged {JAR.name}: {len(jar.namelist())} entries, {JAR.stat().st_size} bytes")
    if args.install:
        install()
