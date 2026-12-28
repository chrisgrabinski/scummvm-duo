#include <cxxtest/TestSuite.h>

#include "engines/scumm/dualscreen/games.h"
#include "engines/scumm/detection.h"

// ScummVM Duo: which versions of the games get the interface on the lower screen. All others
// must keep their normal picture, else they would be without verbs.
class SplitScreenGamesTestSuite : public CxxTest::TestSuite {
	static Scumm::GameSettings game(byte id, byte version, Common::Platform platform = Common::kPlatformDOS, byte heversion = 0) {
		Scumm::GameSettings g = {};
		g.id = id;
		g.version = version;
		g.heversion = heversion;
		g.platform = platform;
		return g;
	}

public:
	void test_games_with_an_interface() {
		TS_ASSERT(Scumm::canSplitScreen(game(Scumm::GID_MONKEY, 5), Common::EN_ANY, false));
		TS_ASSERT(Scumm::canSplitScreen(game(Scumm::GID_INDY3, 3), Common::DE_DEU, false));
		TS_ASSERT(Scumm::canSplitScreen(game(Scumm::GID_TENTACLE, 6), Common::FR_FRA, false));
		TS_ASSERT(Scumm::canSplitScreen(game(Scumm::GID_MANIAC, 2), Common::EN_ANY, false));
		TS_ASSERT(Scumm::canSplitScreen(game(Scumm::GID_ZAK, 3, Common::kPlatformFMTowns), Common::EN_ANY, false));
	}

	void test_two_byte_fonts_keep_the_normal_picture() {
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_ZAK, 3, Common::kPlatformFMTowns), Common::JA_JPN, true));
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_MONKEY, 5), Common::JA_JPN, true));
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_INDY4, 5), Common::KO_KOR, true));
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_MONKEY2, 5), Common::ZH_TWN, true));
	}

	void test_hebrew_keeps_the_normal_picture() {
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_TENTACLE, 6), Common::HE_ISR, false));
	}

	void test_other_platforms_and_engine_versions() {
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_MONKEY, 5, Common::kPlatformFMTowns), Common::EN_ANY, false));
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_MANIAC, 1, Common::kPlatformNES), Common::EN_ANY, false));
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_FT, 7), Common::EN_ANY, false));
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_CMI, 8), Common::EN_ANY, false));
		TS_ASSERT(!Scumm::canSplitScreen(game(Scumm::GID_HEGAME, 6, Common::kPlatformDOS, 60), Common::EN_ANY, false));
	}
};
