#include <cxxtest/TestSuite.h>

#include "backends/graphics/dualscreen/split-screen-layout.h"

// ScummVM Duo: the layout of a game's interface on the lower screen. These
// check what must hold for any layout, rather than pixel positions: everything
// lands inside the area, tap areas don't overlap, a tap on an element reaches
// that element in the game, and the game's column order is kept.
class SplitScreenLayoutTestSuite : public CxxTest::TestSuite {
	typedef OSystem::SplitScreenElement Element;

	static Element element(uint8 role, int x, int y, int w, int h) {
		Element e;
		e.group = role;
		e.src = Common::Rect(x, y, x + w, y + h);
		return e;
	}

	// The interface of a SCUMM v5 game (Monkey Island): a sentence line, three columns
	// of three verbs, and two columns of inventory names with scroll arrows
	static Common::Array<Element> textInterface() {
		Common::Array<Element> e;
		e.push_back(element(OSystem::kSplitSentence, 0, 144, 320, 8));
		const int verbX[3] = {8, 56, 112};
		for (int col = 0; col < 3; col++)
			for (int row = 0; row < 3; row++)
				e.push_back(element(OSystem::kSplitVerb, verbX[col], 152 + row * 8, 40, 8));
		for (int col = 0; col < 2; col++)
			for (int row = 0; row < 2; row++)
				e.push_back(element(OSystem::kSplitInventoryItem, 184 + col * 68, 152 + row * 8, 60, 8));
		e.push_back(element(OSystem::kSplitInventoryArrow, 168, 152, 12, 8));
		e.push_back(element(OSystem::kSplitInventoryArrow, 168, 168, 12, 8));
		return e;
	}

	// The panels of a SCUMM v6 game (Day of the Tentacle): a verb box with nine verb
	// texts, an inventory box with a grid of slots, and the sentence line
	static Common::Array<Element> panelInterface() {
		Common::Array<Element> e;
		e.push_back(element(OSystem::kSplitSentence, 0, 136, 320, 8));
		e.push_back(element(OSystem::kSplitVerbBox, 0, 144, 140, 56));
		for (int col = 0; col < 3; col++)
			for (int row = 0; row < 3; row++)
				e.push_back(element(OSystem::kSplitVerbText, 4 + col * 46, 148 + row * 16, 40, 12));
		e.push_back(element(OSystem::kSplitInventoryBox, 144, 144, 176, 56));
		for (int row = 0; row < 2; row++)
			for (int col = 0; col < 4; col++)
				e.push_back(element(OSystem::kSplitInventorySlot, 160 + col * 40, 152 + row * 24, 40, 24));
		return e;
	}

	static const Common::Rect &lowerScreen() {
		// The Duo's lower display, as the backend passes it
		static const Common::Rect area(0, 0, 1280, 960);
		return area;
	}

	static void checkCells(const SplitScreenLayout &layout, const Common::Rect &area) {
		const Common::Array<SplitScreenLayout::Cell> &cells = layout.cells();
		TS_ASSERT(!cells.empty());
		for (uint i = 0; i < cells.size(); i++) {
			const SplitScreenLayout::Cell &c = cells[i];
			// A cell is drawn, tapped, or both: the panel layout draws the verb box whole
			// and puts tap areas without a drawing of their own over its texts
			TS_ASSERT(!c.draw.isEmpty() || !c.hit.isEmpty());
			if (!c.draw.isEmpty())
				TS_ASSERT(area.contains(c.draw));
			if (c.hit.isEmpty())
				continue;
			TS_ASSERT(area.contains(c.hit));
			for (uint j = i + 1; j < cells.size(); j++) {
				if (!cells[j].hit.isEmpty())
					TS_ASSERT(!c.hit.intersects(cells[j].hit));
			}
		}
	}

	// A tap in the middle of each element reaches that element in the game, and the
	// way back lands on its tap area
	static void checkTaps(const SplitScreenLayout &layout) {
		const Common::Array<SplitScreenLayout::Cell> &cells = layout.cells();
		for (uint i = 0; i < cells.size(); i++) {
			const SplitScreenLayout::Cell &c = cells[i];
			if (c.hit.isEmpty() || c.lower)
				continue;
			const Common::Point tap((c.hit.left + c.hit.right) / 2, (c.hit.top + c.hit.bottom) / 2);
			const Common::Point game = layout.windowToGame(tap.x, tap.y, 320, 200);
			TS_ASSERT(c.src.contains(game));
			const Common::Point back = layout.gameToWindow(game.x, game.y);
			TS_ASSERT(c.hit.contains(back));
		}
	}

	static const SplitScreenLayout::Cell *cellFor(const SplitScreenLayout &layout, const Common::Rect &src) {
		for (uint i = 0; i < layout.cells().size(); i++) {
			if (layout.cells()[i].src == src)
				return &layout.cells()[i];
		}
		return nullptr;
	}

public:
	void test_text_interface_fits() {
		SplitScreenLayout layout;
		layout.setElements(textInterface());
		layout.compute(lowerScreen(), 320);
		checkCells(layout, lowerScreen());
		checkTaps(layout);
	}

	void test_text_interface_keeps_columns() {
		SplitScreenLayout layout;
		const Common::Array<Element> elements = textInterface();
		layout.setElements(elements);
		layout.compute(lowerScreen(), 320);
		// The first verb of each column, left to right, stays in that order
		const SplitScreenLayout::Cell *a = cellFor(layout, elements[1].src);
		const SplitScreenLayout::Cell *b = cellFor(layout, elements[4].src);
		const SplitScreenLayout::Cell *c = cellFor(layout, elements[7].src);
		TS_ASSERT(a && b && c);
		if (a && b && c) {
			TS_ASSERT_LESS_THAN(a->draw.left, b->draw.left);
			TS_ASSERT_LESS_THAN(b->draw.left, c->draw.left);
		}
		// And the rows of a column stay one below the other
		const SplitScreenLayout::Cell *top = cellFor(layout, elements[1].src);
		const SplitScreenLayout::Cell *below = cellFor(layout, elements[2].src);
		TS_ASSERT(top && below);
		if (top && below)
			TS_ASSERT_LESS_THAN(top->draw.top, below->draw.top);
	}

	void test_text_interface_is_larger_than_the_game() {
		SplitScreenLayout layout;
		const Common::Array<Element> elements = textInterface();
		layout.setElements(elements);
		layout.compute(lowerScreen(), 320);
		// The point of the lower screen: verbs drawn larger than the game's 8 pixel text
		const SplitScreenLayout::Cell *verb = cellFor(layout, elements[1].src);
		TS_ASSERT(verb);
		if (verb)
			TS_ASSERT_LESS_THAN(8 * 3, verb->draw.height());
	}

	void test_panel_interface_fits() {
		SplitScreenLayout layout;
		layout.setElements(panelInterface());
		layout.compute(lowerScreen(), 320);
		checkCells(layout, lowerScreen());
		checkTaps(layout);
	}

	void test_layout_follows_the_area() {
		// Another lower screen size, and one offset in a window (the stacked fallback)
		const Common::Rect areas[2] = { Common::Rect(0, 0, 640, 480), Common::Rect(0, 720, 1080, 1920) };
		for (int i = 0; i < 2; i++) {
			SplitScreenLayout layout;
			layout.setElements(textInterface());
			layout.compute(areas[i], 320);
			checkCells(layout, areas[i]);
			checkTaps(layout);
		}
	}

	void test_empty_area_has_no_cells() {
		SplitScreenLayout layout;
		layout.setElements(textInterface());
		layout.compute(Common::Rect(), 320);
		TS_ASSERT(layout.cells().empty());
	}

	void test_tap_on_nothing_is_inert() {
		SplitScreenLayout layout;
		layout.setElements(textInterface());
		layout.compute(lowerScreen(), 320);
		// The bottom right corner of the game screen, where no interface element is
		const Common::Point p = layout.windowToGame(lowerScreen().right - 1, lowerScreen().bottom - 1, 320, 200);
		TS_ASSERT_EQUALS(p.x, 319);
		TS_ASSERT_EQUALS(p.y, 199);
	}

	void test_no_elements() {
		SplitScreenLayout layout;
		layout.setElements(Common::Array<Element>());
		layout.compute(lowerScreen(), 320);
		for (uint i = 0; i < layout.cells().size(); i++)
			TS_ASSERT(lowerScreen().contains(layout.cells()[i].draw));
	}
};
