<?php

namespace App\Domain\Home\Http\Controllers;

use App\Domain\Games\Services\PublicGameCatalog;
use Illuminate\Http\RedirectResponse;
use Illuminate\Http\Request;
use Illuminate\Routing\Controller;
use Inertia\Inertia;
use Inertia\Response;

class HomeController extends Controller
{
    public function index(Request $request, PublicGameCatalog $catalog): Response|RedirectResponse
    {
        if ($request->query('origem') === 'android') {
            return redirect()->route('mobile.home');
        }

        $filters = $catalog->filters($request);

        return Inertia::render('Home/Index', [
            'games' => $catalog->paginate($filters)->withQueryString(),
            'filters' => $filters,
        ]);
    }

    public function mobile(Request $request, PublicGameCatalog $catalog): Response
    {
        return Inertia::render('Home/Index', [
            'mobile' => true,
            'filters' => $catalog->filters($request),
        ]);
    }
}

